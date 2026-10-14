package com.gym.gateway;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class PaymentGatewayRegistry {

    private final Map<String, PaymentGateway> gateways = new ConcurrentHashMap<>();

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
            throw new IllegalArgumentException("Unsupported payment gateway: " + gatewayId + ". Available: " + gateways.keySet());
        }
        return gateway;
    }

    public boolean hasGateway(String gatewayId) {
        return gatewayId != null && gateways.containsKey(gatewayId.toUpperCase());
    }

    public List<String> getAvailableGateways() {
        return List.copyOf(gateways.keySet());
    }
}

