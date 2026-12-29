package com.bontu.evms.event.event;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<Event, UUID> {
    Page<Event> findByOrganizerId(Long organizerId, Pageable pageable);
}
