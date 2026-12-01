package com.ecommerce.payment.repository;

import com.ecommerce.payment.domain.Refund;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefundRepository extends JpaRepository<Refund, UUID> {

    List<Refund> findByPaymentIdOrderByCreatedAtAsc(UUID paymentId);

    /** Completed plus in-flight refunds, so concurrent requests cannot over-refund. */
    @Query("""
            select coalesce(sum(r.amount), 0) from Refund r
            where r.paymentId = :paymentId and r.status <> com.ecommerce.payment.domain.Refund$Status.FAILED""")
    BigDecimal committedAmount(@Param("paymentId") UUID paymentId);
}
