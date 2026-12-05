package com.networth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class OneTimeCodeServiceTest {

    @Test
    void codeIsConsumedExactlyOnce() {
        OneTimeCodeService service = new OneTimeCodeService();
        String code = service.issue("user-1");

        assertEquals("user-1", service.consume(code).orElseThrow());
        assertTrue(service.consume(code).isEmpty());
    }

    @Test
    void distinctCodesResolveToTheirOwnUsers() {
        OneTimeCodeService service = new OneTimeCodeService();
        String codeA = service.issue("u-a");
        String codeB = service.issue("u-b");

        assertEquals("u-a", service.consume(codeA).orElseThrow());
        assertEquals("u-b", service.consume(codeB).orElseThrow());
    }

    @Test
    void expiredCodeIsRejected() {
        OneTimeCodeService service = new OneTimeCodeService(Duration.ZERO);
        String code = service.issue("user-1");

        assertTrue(service.consume(code).isEmpty());
    }

    @Test
    void nullBlankAndUnknownCodesAreRejected() {
        OneTimeCodeService service = new OneTimeCodeService();

        assertTrue(service.consume(null).isEmpty());
        assertTrue(service.consume("").isEmpty());
        assertTrue(service.consume("   ").isEmpty());
        assertTrue(service.consume("never-issued").isEmpty());
    }
}