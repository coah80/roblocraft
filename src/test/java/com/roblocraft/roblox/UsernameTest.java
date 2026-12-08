package com.roblocraft.roblox;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UsernameTest {
    @Test void acceptsEmptyResetAndAsciiNames() {
        assertTrue(UsernameState.valid(""));
        assertTrue(UsernameState.valid("a_0"));
        assertTrue(UsernameState.valid("FixtureUser"));
        assertTrue(UsernameState.valid("A".repeat(20)));
        assertTrue(UsernameState.valid("david.baszucki"));
    }

    @Test void rejectsLengthWhitespaceUnicodeAndPunctuation() {
        for (String name : new String[]{"ab", "A".repeat(21), " abc", "abc ", "a-b", ".ab", "ab.", "a..b", "a\nb", "caf\u00e9", "\uff21bc", "a\ud83d\ude00b"})
            assertFalse(UsernameState.valid(name), name);
        assertFalse(UsernameState.valid(null));
    }

    @Test void limitsChangesAtExactTenSecondBoundary() {
        var limit = new UsernameState.RateLimit();
        assertTrue(limit.accept(0));
        assertFalse(limit.accept(0));
        assertFalse(limit.accept(9_999_999_999L));
        assertTrue(limit.accept(10_000_000_000L));
        assertFalse(limit.accept(19_999_999_999L));
        assertTrue(limit.accept(20_000_000_000L));
    }

    @Test void rejectedChangesDoNotExtendCooldownAndPlayersAreIndependent() {
        var first = new UsernameState.RateLimit();
        var second = new UsernameState.RateLimit();
        assertTrue(first.accept(123));
        assertFalse(first.accept(5_000_000_123L));
        assertTrue(second.accept(5_000_000_123L));
        assertTrue(first.accept(10_000_000_123L));
        assertFalse(second.accept(10_000_000_123L));
    }
}
