package com.ecommerce.user.repository;

import com.ecommerce.user.domain.AccountStatus;
import com.ecommerce.user.domain.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {

    /** Emails are stored normalised (lower case). */
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    @Query("""
            select u from User u
            where (:email is null or u.email like concat('%', cast(:email as string), '%'))
              and (:status is null or u.status = :status)""")
    Page<User> search(@Param("email") String email, @Param("status") AccountStatus status, Pageable pageable);
}
