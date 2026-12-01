package com.ecommerce.order.ordering;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    /** All state changes lock the row first, so competing events and requests are serialised. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> lockById(@Param("id") UUID id);

    @Query("""
            select o from Order o
            where (:userId is null or o.userId = :userId)
              and (:status is null or o.status = :status)""")
    Page<Order> search(@Param("userId") UUID userId, @Param("status") OrderStatus status, Pageable pageable);

    @Query("select o.id from Order o where o.status = :status and o.createdAt < :cutoff order by o.createdAt")
    List<UUID> findIdsByStatusOlderThan(@Param("status") OrderStatus status, @Param("cutoff") Instant cutoff,
            Limit limit);

    long countByStatus(OrderStatus status);

    @Query("select coalesce(sum(o.total), 0) from Order o where o.status in :statuses")
    BigDecimal sumTotals(@Param("statuses") Collection<OrderStatus> statuses);
}
