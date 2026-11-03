package com.gym.payment.mpesa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.dto.BillingDTOs.InitiateMpesaPaymentRequest;
import com.gym.dto.BillingDTOs.MpesaPaymentStatusResponse;
import com.gym.dto.BillingDTOs.PaymentOptionsResponse;
import com.gym.dto.BillingDTOs.ProrationPreviewResponse;
import com.gym.dto.PagedResponse;
import com.gym.entity.*;
import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.exception.WebhookVerificationException;
import com.gym.repository.*;
import com.gym.service.AuditService;
import com.gym.service.BillingService;
import com.gym.service.SubscriptionLifecycleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * M-Pesa Lipa Na M-Pesa Online (STK Push) payments.
 *
 * Flow: {@link #initiate} sends a PIN prompt to the member's phone and records a PENDING
 * request. The outcome is learned by polling Daraja's STK Query ({@link #refresh}, driven by
 * the UI and by {@link MpesaReconciliationJob}) and, when a public callback URL is configured,
 * by Safaricom's callback ({@link #handleCallback}).
 *
 * Security: a membership is only activated after Daraja itself reports ResultCode 0 for the
 * CheckoutRequestID via STK Query. A callback can never activate anything on its own word, so a
 * forged callback (even with a leaked token) cannot create a free membership. Fulfilment runs
 * under a row lock and only from PENDING, so it happens exactly once.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MpesaPaymentService {

    static final int DUPLICATE_PROMPT_WINDOW_SECONDS = 90;
    static final int FIRST_QUERY_AFTER_SECONDS = 8;
    /** Daraja (especially the sandbox) rate-limits STK Query, so status checks are spaced out. */
    static final int MIN_QUERY_INTERVAL_SECONDS = 10;
    /** After an HTTP 429 from Daraja, wait this long before asking again. */
    static final int RATE_LIMIT_BACKOFF_SECONDS = 30;
    static final int EXPIRE_AFTER_MINUTES = 10;
    private static final Pattern RECEIPT = Pattern.compile("^[A-Z0-9]{10}$");

    private final MpesaProperties props;
    private final DarajaClient daraja;
    private final MpesaPaymentRequestRepository requests;
    private final MemberProfileRepository profiles;
    private final MembershipPlanRepository plans;
    private final MemberSubscriptionRepository subscriptions;
    private final UserRepository users;
    private final WebhookEventRepository webhookEvents;
    private final BillingService billingService;
    private final SubscriptionLifecycleService lifecycleService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PaymentOptionsResponse paymentOptions() {
        return PaymentOptionsResponse.builder()
                .cash(true)
                .mpesa(props.isConfigured())
                .mpesaEnvironment(props.isConfigured() ? props.getEnvironment().toLowerCase() : null)
                .currency(BillingService.CURRENCY)
                .build();
    }

    // ------------------------------------------------------------------------------------
    // Initiate
    // ------------------------------------------------------------------------------------

    @Transactional
    public MpesaPaymentStatusResponse initiate(InitiateMpesaPaymentRequest req, String actorEmail) {
        if (!props.isConfigured()) {
            throw new BusinessRuleException("MPESA_NOT_CONFIGURED",
                    "M-Pesa payments are not set up yet. Please pay cash at the front desk.");
        }

        User actor = users.findByEmail(actorEmail).orElseThrow(() -> new AccessDeniedException("Unknown user"));
        boolean isMember = actor.getRole() == Role.ROLE_MEMBER;
        if (!isMember && actor.getRole() != Role.ROLE_ADMIN && actor.getRole() != Role.ROLE_SUPER_ADMIN) {
            throw new AccessDeniedException("Only administrators can take payments for members.");
        }

        String phone = PhoneNumbers.normalizeKenyan(req.getPhone());
        if (phone == null) {
            throw new IllegalArgumentException("Enter a valid Safaricom number, e.g. 0712 345 678.");
        }

        MembershipPlan plan = plans.findById(req.getPlanId())
                .filter(p -> Boolean.TRUE.equals(p.getIsActive()))
                .orElseThrow(() -> new ResourceNotFoundException("Membership plan not found"));

        MemberProfile profile;
        MemberSubscription subscription = null;
        BigDecimal amount;

        if (req.getPurpose() == MpesaPaymentPurpose.UPGRADE) {
            if (req.getSubscriptionId() == null) {
                throw new IllegalArgumentException("Choose the subscription to upgrade.");
            }
            subscription = subscriptions.findById(req.getSubscriptionId())
                    .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));
            profile = subscription.getMemberProfile();
            if (isMember && !profile.getUser().getId().equals(actor.getId())) {
                throw new AccessDeniedException("You can only upgrade your own membership.");
            }
            if (subscription.getStatus() == SubscriptionStatus.CANCELLED || subscription.getStatus() == SubscriptionStatus.EXPIRED) {
                throw new IllegalStateException("Only active or frozen memberships can be upgraded.");
            }
            ProrationPreviewResponse proration = lifecycleService.previewProration(subscription.getId(), plan.getId());
            amount = proration.getNetChargeToday();

            if (amount.signum() == 0) {
                // Nothing to collect (e.g. moving to a cheaper plan): apply straight away
                lifecycleService.applyUpgrade(subscription, plan, BigDecimal.ZERO, PaymentMethod.MPESA, null, actorEmail);
                return MpesaPaymentStatusResponse.builder()
                        .status(MpesaPaymentStatus.SUCCESS)
                        .purpose(MpesaPaymentPurpose.UPGRADE)
                        .memberProfileId(profile.getId())
                        .memberName(profile.getUser().getFullName())
                        .memberCode(profile.getMemberCode())
                        .planName(plan.getName())
                        .amount(BigDecimal.ZERO)
                        .message("Plan changed to " + plan.getName() + ". Nothing to pay.")
                        .build();
            }
        } else {
            if (isMember) {
                profile = profiles.findByUserId(actor.getId())
                        .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));
            } else {
                if (req.getMemberProfileId() == null) {
                    throw new IllegalArgumentException("Choose the member who is paying.");
                }
                profile = profiles.findById(req.getMemberProfileId())
                        .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
            }
            amount = plan.getPrice();
        }

        long wholeShillings = amount.setScale(0, RoundingMode.CEILING).longValueExact();
        if (wholeShillings < 1) {
            throw new IllegalArgumentException("Amount must be at least KES 1.");
        }

        // Protect members from being prompted (and charged) twice by a double click
        if (requests.existsByMemberProfileIdAndStatusAndCreatedAtAfter(profile.getId(), MpesaPaymentStatus.PENDING,
                LocalDateTime.now().minusSeconds(props.getDuplicatePromptWindowSeconds()))) {
            throw new BusinessRuleException("MPESA_PROMPT_PENDING",
                    "A payment prompt was already sent to this member. Ask them to check their phone, or wait a minute and try again.");
        }

        DarajaClient.StkPushResult push;
        try {
            push = daraja.stkPush(phone, wholeShillings, props.getAccountReference(),
                    req.getPurpose() == MpesaPaymentPurpose.UPGRADE ? "Plan upgrade" : "Membership");
        } catch (MpesaException e) {
            log.warn("[MPESA] STK push failed for member {}: {}", profile.getMemberCode(), e.getMessage());
            throw new BusinessRuleException("MPESA_ERROR", e.getUserMessage());
        }

        MpesaPaymentRequest saved = requests.save(MpesaPaymentRequest.builder()
                .checkoutRequestId(push.checkoutRequestId())
                .merchantRequestId(push.merchantRequestId())
                .memberProfile(profile)
                .purpose(req.getPurpose())
                .plan(plan)
                .subscription(subscription)
                .amount(BigDecimal.valueOf(wholeShillings).setScale(2))
                .phone(phone)
                .status(MpesaPaymentStatus.PENDING)
                .initiatedBy(actor)
                .build());

        auditService.log("MPESA_PROMPT_SENT", "MPESA_PAYMENT", saved.getId().toString(),
                String.format("STK push of KES %d to %s for %s (%s) – %s %s",
                        wholeShillings, PhoneNumbers.mask(phone), profile.getUser().getFullName(), profile.getMemberCode(),
                        req.getPurpose(), plan.getName()),
                actor.getEmail(), actor.getRole().name());

        return toResponse(saved);
    }

    // ------------------------------------------------------------------------------------
    // Status / confirmation
    // ------------------------------------------------------------------------------------

    /** Returns the request's status, checking with Daraja first if it is still pending. */
    @Transactional
    public MpesaPaymentStatusResponse getStatus(UUID id, String actorEmail) {
        MpesaPaymentRequest request = requests.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment request not found"));
        authorizeView(request, actorEmail);

        if (request.getStatus() == MpesaPaymentStatus.PENDING && isDueForQuery(request)) {
            request = refresh(id);
        }
        return toResponse(request);
    }

    /**
     * Asks Daraja for the authoritative result of a pending request and applies it.
     * Safe to call concurrently: the row is locked and only PENDING requests change.
     */
    @Transactional
    public MpesaPaymentRequest refresh(UUID id) {
        MpesaPaymentRequest request = requests.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment request not found"));
        if (request.getStatus().isFinal() || !props.isConfigured()) {
            return request;
        }

        request.setLastCheckedAt(LocalDateTime.now());
        DarajaClient.StkQueryResult result;
        try {
            result = daraja.stkQuery(request.getCheckoutRequestId());
        } catch (MpesaException e) {
            if (e.isRateLimited()) {
                // lastCheckedAt in the future pushes the next poll/reconcile back
                request.setLastCheckedAt(LocalDateTime.now().plusSeconds(props.getRateLimitBackoffSeconds()));
                log.info("[MPESA] Daraja rate limit hit for {}; backing off {}s", request.getCheckoutRequestId(), props.getRateLimitBackoffSeconds());
            } else {
                log.warn("[MPESA] Status check failed for {}: {}", request.getCheckoutRequestId(), e.getMessage());
            }
            expireIfStale(request);
            return requests.save(request);
        }

        if (result.pending()) {
            expireIfStale(request);
        } else {
            applyResult(request, result.resultCode(), result.resultDesc());
        }
        return requests.save(request);
    }

    private void applyResult(MpesaPaymentRequest request, int resultCode, String resultDesc) {
        if (resultCode == 0) {
            fulfil(request);
            return;
        }
        request.setStatus(statusFor(resultCode));
        request.setResultCode(resultCode);
        request.setResultDesc(friendlyMessage(resultCode, resultDesc));
        request.setCompletedAt(LocalDateTime.now());
        log.info("[MPESA] {} ended {} (code {}): {}", request.getCheckoutRequestId(), request.getStatus(), resultCode, resultDesc);
    }

    /** Activates the membership / upgrade. Only reached from PENDING under a row lock. */
    private void fulfil(MpesaPaymentRequest request) {
        String reference = request.getMpesaReceipt() != null ? request.getMpesaReceipt() : request.getCheckoutRequestId();
        String actorEmail = request.getInitiatedBy() != null ? request.getInitiatedBy().getEmail() : null;
        Payment payment;

        if (request.getPurpose() == MpesaPaymentPurpose.UPGRADE) {
            MemberSubscription sub = request.getSubscription();
            if (sub == null || sub.getStatus() == SubscriptionStatus.CANCELLED || sub.getStatus() == SubscriptionStatus.EXPIRED) {
                // Money arrived but the upgrade target is gone: never lose track of it
                request.setStatus(MpesaPaymentStatus.SUCCESS);
                request.setResultCode(0);
                request.setResultDesc("Payment received but the membership could not be upgraded automatically. Staff will assist.");
                request.setCompletedAt(LocalDateTime.now());
                auditService.log("MPESA_NEEDS_ATTENTION", "MPESA_PAYMENT", request.getId().toString(),
                        "Confirmed M-Pesa payment " + reference + " could not be applied: subscription no longer active");
                return;
            }
            payment = lifecycleService.applyUpgrade(sub, request.getPlan(), request.getAmount(), PaymentMethod.MPESA, reference, actorEmail);
        } else {
            payment = billingService.activateMembership(request.getMemberProfile(), request.getPlan(), request.getAmount(),
                    PaymentMethod.MPESA, reference, request.getInitiatedBy(), null,
                    "M-Pesa payment from " + PhoneNumbers.mask(request.getPhone()));
        }

        request.setPayment(payment);
        request.setStatus(MpesaPaymentStatus.SUCCESS);
        request.setResultCode(0);
        request.setResultDesc("Payment received");
        request.setCompletedAt(LocalDateTime.now());

        auditService.log("MPESA_PAYMENT_CONFIRMED", "MPESA_PAYMENT", request.getId().toString(),
                String.format("M-Pesa payment of KES %s confirmed by Daraja for %s (ref %s)",
                        request.getAmount(), request.getMemberProfile().getMemberCode(), reference));
    }

    private void expireIfStale(MpesaPaymentRequest request) {
        if (request.getCreatedAt() != null && request.getCreatedAt().isBefore(LocalDateTime.now().minusMinutes(props.getExpireAfterMinutes()))) {
            request.setStatus(MpesaPaymentStatus.EXPIRED);
            request.setResultDesc("No confirmation was received from M-Pesa. If money was deducted, record it using the M-Pesa code.");
            request.setCompletedAt(LocalDateTime.now());
        }
    }

    private boolean isDueForQuery(MpesaPaymentRequest request) {
        LocalDateTime now = LocalDateTime.now();
        boolean oldEnough = request.getCreatedAt() == null || request.getCreatedAt().isBefore(now.minusSeconds(props.getFirstQueryAfterSeconds()));
        boolean notJustChecked = request.getLastCheckedAt() == null
                || request.getLastCheckedAt().isBefore(now.minusSeconds(props.getMinQueryIntervalSeconds()));
        return oldEnough && notJustChecked;
    }

    // ------------------------------------------------------------------------------------
    // Callback (optional: requires a public HTTPS URL)
    // ------------------------------------------------------------------------------------

    @Transactional
    public void handleCallback(String rawPayload, String presentedToken, String sourceIp) {
        verifyCallbackOrigin(presentedToken, sourceIp);

        JsonNode callback;
        try {
            callback = objectMapper.readTree(rawPayload).path("Body").path("stkCallback");
        } catch (Exception e) {
            throw new WebhookVerificationException("Malformed M-Pesa callback payload");
        }
        String checkoutRequestId = callback.path("CheckoutRequestID").asText("");
        if (checkoutRequestId.isBlank() || !callback.has("ResultCode")) {
            throw new WebhookVerificationException("M-Pesa callback missing CheckoutRequestID/ResultCode");
        }
        int resultCode = callback.path("ResultCode").asInt(-1);
        String resultDesc = callback.path("ResultDesc").asText("");

        WebhookEvent event = webhookEvents.findByGatewayAndEventId("MPESA", checkoutRequestId)
                .orElseGet(() -> WebhookEvent.builder()
                        .gateway("MPESA")
                        .eventId(checkoutRequestId)
                        .eventType(resultCode == 0 ? "mpesa.stk.success" : "mpesa.stk.failed")
                        .payload(rawPayload)
                        .build());
        if ("PROCESSED".equals(event.getStatus())) {
            return; // Safaricom retry of a callback we already handled
        }

        var match = requests.findByCheckoutRequestId(checkoutRequestId);
        if (match.isEmpty()) {
            log.warn("[MPESA] Callback for unknown CheckoutRequestID {} ignored", checkoutRequestId);
            event.setStatus("IGNORED");
            event.setErrorMessage("Unknown CheckoutRequestID");
            webhookEvents.save(event);
            return;
        }

        MpesaPaymentRequest request = requests.findByIdForUpdate(match.get().getId()).orElseThrow();
        if (!request.getStatus().isFinal()) {
            if (resultCode == 0) {
                captureCallbackMetadata(request, callback.path("CallbackMetadata").path("Item"));
                if (request.getPaidAmount() != null && request.getPaidAmount().compareTo(request.getAmount()) < 0) {
                    request.setStatus(MpesaPaymentStatus.FAILED);
                    request.setResultCode(resultCode);
                    request.setResultDesc("Amount paid (KES " + request.getPaidAmount() + ") is less than the amount due.");
                    request.setCompletedAt(LocalDateTime.now());
                    auditService.log("MPESA_AMOUNT_MISMATCH", "MPESA_PAYMENT", request.getId().toString(),
                            "Callback reported KES " + request.getPaidAmount() + " for a KES " + request.getAmount() + " request");
                } else {
                    // Never trust the callback alone: confirm with Daraja before activating
                    confirmWithDaraja(request);
                }
            } else {
                applyResult(request, resultCode, resultDesc);
            }
            requests.save(request);
        }

        event.setStatus("PROCESSED");
        event.setProcessedAt(LocalDateTime.now());
        webhookEvents.save(event);
    }

    private void confirmWithDaraja(MpesaPaymentRequest request) {
        request.setLastCheckedAt(LocalDateTime.now());
        try {
            DarajaClient.StkQueryResult result = daraja.stkQuery(request.getCheckoutRequestId());
            if (!result.pending()) {
                applyResult(request, result.resultCode(), result.resultDesc());
            }
        } catch (MpesaException e) {
            // Leave PENDING; the reconciliation job will confirm it shortly
            log.warn("[MPESA] Could not confirm callback for {} yet: {}", request.getCheckoutRequestId(), e.getMessage());
        }
    }

    private void captureCallbackMetadata(MpesaPaymentRequest request, JsonNode items) {
        if (!items.isArray()) return;
        for (JsonNode item : items) {
            String name = item.path("Name").asText();
            JsonNode value = item.path("Value");
            if ("MpesaReceiptNumber".equals(name)) {
                String receipt = value.asText("").toUpperCase();
                if (RECEIPT.matcher(receipt).matches() && !requests.existsByMpesaReceiptIgnoreCase(receipt)) {
                    request.setMpesaReceipt(receipt);
                }
            } else if ("Amount".equals(name) && value.isNumber()) {
                request.setPaidAmount(value.decimalValue().setScale(2, RoundingMode.HALF_UP));
            }
        }
    }

    private void verifyCallbackOrigin(String presentedToken, String sourceIp) {
        String expected = props.getCallbackToken();
        if (!StringUtils.hasText(expected)) {
            throw new WebhookVerificationException("M-Pesa callback token is not configured");
        }
        if (presentedToken == null || !MessageDigest.isEqual(
                presentedToken.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8))) {
            throw new WebhookVerificationException("Invalid M-Pesa callback token");
        }
        if (StringUtils.hasText(props.getAllowedIps())) {
            Set<String> allowed = Arrays.stream(props.getAllowedIps().split(","))
                    .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
            if (sourceIp == null || !allowed.contains(sourceIp)) {
                throw new WebhookVerificationException("M-Pesa callback from non-allowlisted IP " + sourceIp);
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Admin listing & mapping
    // ------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PagedResponse<MpesaPaymentStatusResponse> listRecent(int page, int size) {
        Page<MpesaPaymentRequest> result = requests.findAllByOrderByCreatedAtDesc(
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size))));
        return PagedResponse.fromPage(result, result.getContent().stream().map(this::toResponse).toList());
    }

    private void authorizeView(MpesaPaymentRequest request, String actorEmail) {
        User actor = users.findByEmail(actorEmail).orElseThrow(() -> new AccessDeniedException("Unknown user"));
        if (actor.getRole() == Role.ROLE_ADMIN || actor.getRole() == Role.ROLE_SUPER_ADMIN) return;
        if (actor.getRole() == Role.ROLE_MEMBER && request.getMemberProfile().getUser().getId().equals(actor.getId())) return;
        throw new AccessDeniedException("You cannot view this payment.");
    }

    MpesaPaymentStatusResponse toResponse(MpesaPaymentRequest r) {
        MemberProfile profile = r.getMemberProfile();
        String message = switch (r.getStatus()) {
            case PENDING -> "Waiting for the PIN to be entered on " + PhoneNumbers.mask(r.getPhone()) + "…";
            case SUCCESS -> r.getResultDesc() != null && !"Payment received".equals(r.getResultDesc())
                    ? r.getResultDesc()
                    : "Payment received" + (r.getMpesaReceipt() != null ? " · M-Pesa ref " + r.getMpesaReceipt() : "");
            default -> r.getResultDesc();
        };
        return MpesaPaymentStatusResponse.builder()
                .id(r.getId())
                .status(r.getStatus())
                .purpose(r.getPurpose())
                .memberProfileId(profile.getId())
                .memberName(profile.getUser().getFullName())
                .memberCode(profile.getMemberCode())
                .planName(r.getPlan() != null ? r.getPlan().getName() : null)
                .amount(r.getAmount())
                .phone(PhoneNumbers.mask(r.getPhone()))
                .mpesaReceipt(r.getMpesaReceipt())
                .message(message)
                .resultCode(r.getResultCode())
                .invoiceNumber(r.getPayment() != null ? r.getPayment().getInvoiceNumber() : null)
                .createdAt(r.getCreatedAt())
                .completedAt(r.getCompletedAt())
                .build();
    }

    static MpesaPaymentStatus statusFor(int resultCode) {
        return switch (resultCode) {
            case 0 -> MpesaPaymentStatus.SUCCESS;
            case 1032 -> MpesaPaymentStatus.CANCELLED;
            case 1037, 1019 -> MpesaPaymentStatus.TIMEOUT;
            default -> MpesaPaymentStatus.FAILED;
        };
    }

    static String friendlyMessage(int resultCode, String resultDesc) {
        return switch (resultCode) {
            case 1032 -> "The M-Pesa prompt was cancelled on the phone.";
            case 1037 -> "No response from the phone. Make sure it is on and unlocked, then try again.";
            case 1019 -> "The M-Pesa prompt expired before the PIN was entered.";
            case 1 -> "Insufficient M-Pesa balance.";
            case 2001 -> "Wrong M-Pesa PIN entered.";
            case 1001 -> "Another M-Pesa transaction is in progress on this phone. Wait a minute and try again.";
            case 1025, 9999 -> "M-Pesa could not deliver the prompt. Please try again.";
            default -> StringUtils.hasText(resultDesc) ? resultDesc : "The M-Pesa payment was not completed.";
        };
    }
}
