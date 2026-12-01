package com.ecommerce.payment.api;

import com.ecommerce.payment.domain.Payment;
import com.ecommerce.payment.domain.PaymentStatus;
import com.ecommerce.payment.domain.Refund;
import com.ecommerce.payment.gateway.PaymentSimulation;
import com.ecommerce.payment.gateway.RefundSimulation;
import com.ecommerce.payment.webhook.WebhookService;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PaymentDtos {

    private PaymentDtos() {
    }

    /** There are deliberately no card or bank fields. */
    public record InitiatePaymentRequest(
            @NotNull UUID orderId,
            @NotNull UUID userId,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull @Pattern(regexp = "^USD$", message = "only USD is supported") String currency,
            PaymentSimulation simulation) {
    }

    public record RefundPaymentRequest(
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @Size(max = 200) String reason,
            RefundSimulation simulation) {
    }

    public record SimulateCallbackRequest(
            @NotNull Outcome outcome,
            @Min(1) @Max(5) Integer deliveries) {

        public enum Outcome {
            SUCCESS,
            FAILURE
        }
    }

    public record SimulateCallbackResponse(List<WebhookService.Outcome> deliveries) {
    }

    public record WebhookResponse(WebhookService.Outcome result) {
    }

    public record PaymentResponse(UUID id, UUID orderId, UUID userId, BigDecimal amount, String currency,
            PaymentStatus status, String simulation, String gatewayReference, String failureReason,
            BigDecimal refundedAmount, Instant createdAt, Instant updatedAt) {

        static PaymentResponse from(Payment p) {
            return new PaymentResponse(p.getId(), p.getOrderId(), p.getUserId(), p.getAmount(), p.getCurrency(),
                    p.getStatus(), p.getSimulation(), p.getGatewayReference(), p.getFailureReason(),
                    p.getRefundedAmount(), p.getCreatedAt(), p.getUpdatedAt());
        }
    }

    public record RefundResponse(UUID id, UUID paymentId, BigDecimal amount, Refund.Status status, String reason,
            String failureReason, Instant createdAt) {

        static RefundResponse from(Refund r) {
            return new RefundResponse(r.getId(), r.getPaymentId(), r.getAmount(), r.getStatus(), r.getReason(),
                    r.getFailureReason(), r.getCreatedAt());
        }
    }
}
