package com.gym.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Year;

/**
 * Issues collision-free, human-friendly invoice numbers (e.g. {@code INV-2026-001042})
 * from a database sequence. Replaces the previous time-based scheme, which repeated every
 * few hours and could violate the unique constraint under concurrent payments.
 */
@Component
@RequiredArgsConstructor
public class InvoiceNumberGenerator {

    private final JdbcTemplate jdbcTemplate;

    public String next() {
        Long value = jdbcTemplate.queryForObject("SELECT nextval('invoice_number_seq')", Long.class);
        return String.format("INV-%d-%06d", Year.now().getValue(), value);
    }
}
