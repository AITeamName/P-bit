package com.pbit.api.domain.event.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pbit.api.domain.event.entity.CoachedElement;

public interface CoachedElementRepository extends JpaRepository<CoachedElement, Long> {
}
