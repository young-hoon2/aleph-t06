package com.aleph.pdsdiary;

import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

class PdsDiaryApplicationTests {
    @Test void seoulMidnightBoundary() {
        assertEquals(LocalDate.of(2026,12,13), Instant.parse("2026-12-12T15:00:00Z").atZone(ZoneId.of("Asia/Seoul")).toLocalDate());
    }
    @Test void durationMinutes() {
        assertEquals(45,Duration.between(LocalDateTime.parse("2026-12-12T09:00"),LocalDateTime.parse("2026-12-12T09:45")).toMinutes());
    }
}
