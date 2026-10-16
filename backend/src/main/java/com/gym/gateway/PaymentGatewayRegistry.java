package com.gym.gateway;

import com.gym.exception.BusinessRuleException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class PaymentGatewayRegistry {

    private final Map<String, PaymentGateway> gateways = new ConcurrentHashMap<>();

    @Value("${gym.payment.mode:SIMULATION}")
    private String paymentMode = "SIMULATION";

    public PaymentGatewayRegistry(List<PaymentGateway> gatewayList) {
        for (PaymentGateway gateway : gatewayList) {
            gateways.put(gateway.getGatewayId().toUpperCase(), gateway);
            log.info("Registered Payment Gateway: {}", gateway.getGatewayId());
        }
    }

    public PaymentGateway getGateway(String gatewayId) {
        if (gatewayId == null) {
            return gateways.get("STRIPE");
        }
        PaymentGateway gateway = gateways.get(gatewayId.toUpperCase());
        if (gateway == null) {
            throw new IllegalArgumentException("Unsupported payment gateway: " + gatewayId);
        }
        if (gateway.isSimulated() && isLiveMode()) {
            log.error("[SECURITY] Refused simulated gateway {} while running in LIVE payment mode", gateway.getGatewayId());
            throw new BusinessRuleException("GATEWAY_UNAVAILABLE",
                    "The " + gateway.getGatewayId() + " payment channel is not available yet. Please pay at the front desk.");
        }
        return gateway;
    }

    /**
     * Resolves a gateway for a charge initiated by a member themselves (not staff).
     */
    public PaymentGateway getSelfServiceGateway(String gatewayId) {
        PaymentGateway gateway = getGateway(gatewayId);
        if (!gateway.supportsSelfService()) {
            log.warn("[SECURITY] Member attempted self-service charge through staff-only gateway {}", gateway.getGatewayId());
            throw new AccessDeniedException("This payment method can only be recorded by gym staff.");
        }
        return gateway;
    }

    public boolean isLiveMode() {
        return "LIVE".equalsIgnoreCase(paymentMode);
    }

    public boolean hasGateway(String gatewayId) {
        return gatewayId != null && gateways.containsKey(gatewayId.toUpperCase());
    }

    public List<String> getAvailableGateways() {
        return gateways.values().stream()
                .filter(g -> !(g.isSimulated() && isLiveMode()))
                .map(g -> g.getGatewayId().toUpperCase())
                .sorted()
                .toList();
    }
}

