package com.ecommerce.payment.api;

import com.ecommerce.payment.api.PaymentDtos.InitiatePaymentRequest;
import com.ecommerce.payment.api.PaymentDtos.PaymentResponse;
import com.ecommerce.payment.api.PaymentDtos.RefundPaymentRequest;
import com.ecommerce.payment.api.PaymentDtos.RefundResponse;
import com.ecommerce.payment.api.PaymentDtos.SimulateCallbackRequest;
import com.ecommerce.payment.api.PaymentDtos.SimulateCallbackResponse;
import com.ecommerce.payment.api.PaymentDtos.WebhookResponse;
import com.ecommerce.payment.domain.PaymentStatus;
import com.ecommerce.payment.gateway.PaymentSimulation;
import com.ecommerce.payment.gateway.RefundSimulation;
import com.ecommerce.payment.repository.PaymentLogRepository;
import com.ecommerce.payment.service.PaymentService;
import com.ecommerce.payment.service.RefundService;
import com.ecommerce.payment.webhook.MockWebhookSender;
import com.ecommerce.payment.webhook.WebhookService;
import com.ecommerce.payment.webhook.WebhookSignatures;
import com.ecommerce.platform.security.CurrentUser;
import com.ecommerce.platform.web.PageResponse;
import com.ecommerce.platform.web.Paging;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService payments;
    private final RefundService refunds;
    private final WebhookService webhooks;
    private final MockWebhookSender mockSender;

    public PaymentController(PaymentService payments, RefundService refunds, WebhookService webhooks,
            MockWebhookSender mockSender) {
        this.payments = payments;
        this.refunds = refunds;
        this.webhooks = webhooks;
        this.mockSender = mockSender;
    }

    /** Customers see their own payments; administrators may pass {@code all=true}. */
    @GetMapping
    PageResponse<PaymentResponse> list(JwtAuthenticationToken auth,
            @RequestParam(defaultValue = "false") boolean all,
            @RequestParam(required = false) UUID orderId,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        CurrentUser caller = CurrentUser.from(auth);
        if (all && !caller.admin()) {
            throw new org.springframework.security.access.AccessDeniedException("Administrator role required");
        }
        var result = payments.search(all ? null : caller.id(), orderId, status,
                Paging.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "createdAt")));
        return new PageResponse<>(result.items().stream().map(PaymentResponse::from).toList(), result.page(),
                result.size(), result.totalElements(), result.totalPages());
    }

    /** Checkout pays automatically through events; this is for testing the payment API directly. */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    ResponseEntity<PaymentResponse> initiate(JwtAuthenticationToken auth,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody InitiatePaymentRequest request) {
        PaymentService.Result result = payments.initiate(CurrentUser.from(auth), idempotencyKey,
                new PaymentService.InitiateCommand(request.orderId(), request.userId(), request.amount(),
                        request.currency(),
                        request.simulation() == null ? PaymentSimulation.SUCCESS : request.simulation()));
        PaymentResponse body = PaymentResponse.from(result.payment());
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .location(URI.create("/api/v1/payments/" + body.id()))
                .header("Idempotent-Replayed", Boolean.toString(result.replayed()))
                .body(body);
    }

    @GetMapping("/{id}")
    PaymentResponse get(JwtAuthenticationToken auth, @PathVariable UUID id) {
        return PaymentResponse.from(payments.get(id, CurrentUser.from(auth)));
    }

    @GetMapping("/{id}/attempts")
    @PreAuthorize("hasRole('ADMIN')")
    List<PaymentLogRepository.Attempt> attempts(@PathVariable UUID id) {
        return payments.attempts(id);
    }

    @PostMapping("/{id}/capture")
    @PreAuthorize("hasRole('ADMIN')")
    PaymentResponse capture(@PathVariable UUID id) {
        return PaymentResponse.from(payments.capture(id));
    }

    @PostMapping("/{id}/refunds")
    @PreAuthorize("hasRole('ADMIN')")
    ResponseEntity<RefundResponse> refund(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody RefundPaymentRequest request) {
        RefundSimulation simulation = request.simulation() == null ? RefundSimulation.SUCCESS : request.simulation();
        if (simulation != RefundSimulation.SUCCESS) {
            payments.requireSimulationEnabled();
        }
        RefundService.Result result = refunds.refund(id, idempotencyKey, request.amount(), request.reason(),
                simulation);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .header("Idempotent-Replayed", Boolean.toString(result.replayed()))
                .body(RefundResponse.from(result.refund()));
    }

    @GetMapping("/{id}/refunds")
    List<RefundResponse> refundsOf(JwtAuthenticationToken auth, @PathVariable UUID id) {
        payments.get(id, CurrentUser.from(auth));
        return refunds.list(id).stream().map(RefundResponse::from).toList();
    }

    @PostMapping("/webhooks/mock")
    WebhookResponse webhook(
            @RequestHeader(name = WebhookSignatures.HEADER, required = false) String signature,
            @RequestBody String rawBody) {
        return new WebhookResponse(webhooks.receive(signature, rawBody));
    }

    /** Makes the mock provider send a signed callback, so testers never handle the secret. */
    @PostMapping("/{id}/simulate-callback")
    @PreAuthorize("hasRole('ADMIN')")
    SimulateCallbackResponse simulateCallback(JwtAuthenticationToken auth, @PathVariable UUID id,
            @Valid @RequestBody SimulateCallbackRequest request) {
        payments.requireSimulationEnabled();
        payments.get(id, CurrentUser.from(auth));
        boolean success = request.outcome() == SimulateCallbackRequest.Outcome.SUCCESS;
        return new SimulateCallbackResponse(mockSender.deliver(id,
                success ? WebhookService.AUTHORIZED : WebhookService.FAILED,
                success ? null : "PAYMENT_DECLINED",
                request.deliveries() == null ? 1 : request.deliveries()));
    }
}
