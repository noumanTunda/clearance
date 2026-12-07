package com.tundalabs.clearance.repository;

import com.tundalabs.clearance.domain.ClearanceRequest;
import com.tundalabs.clearance.domain.ClearanceStatus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClearanceRequestRepository extends JpaRepository<ClearanceRequest, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select request from ClearanceRequest request where request.id = :id")
    Optional<ClearanceRequest> findByIdForUpdate(@Param("id") Long id);

    Optional<ClearanceRequest> findByVerificationCodeAndStatus(
            String verificationCode, ClearanceStatus status);
}
