package com.malak.ledger.repository;

import com.malak.ledger.model.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    long countByStatus(OutboxEvent.EventStatus status);

    @Query(value = "SELECT * FROM outbox_events WHERE status = :#{#status.name()} ORDER BY created_at ASC LIMIT :limit", nativeQuery = true)
    List<OutboxEvent> findByStatusLimit(@Param("status") OutboxEvent.EventStatus status, @Param("limit") int limit);
}