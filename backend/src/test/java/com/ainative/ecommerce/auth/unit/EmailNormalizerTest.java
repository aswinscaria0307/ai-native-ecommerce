package com.ainative.ecommerce.auth.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import com.ainative.ecommerce.auth.application.EmailNormalizer;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** research.md R5: trim, then {@code toLowerCase(Locale.ROOT)}. */
class EmailNormalizerTest {

    private final EmailNormalizer normalizer = new EmailNormalizer();

    @ParameterizedTest(name = "[{index}] \"{0}\" -> \"{1}\"")
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
        "user@example.com|user@example.com",
        "User@Example.COM|user@example.com",
        "  user@example.com|user@example.com",
        "user@example.com  |user@example.com",
        "  USER@Example.Com  |user@example.com",
    })
    void lowercasesAndTrims(String input, String expected) {
        assertThat(normalizer.normalize(input)).isEqualTo(expected);
    }

    @Test
    void trimsTabsAndNewlines() {
        assertThat(normalizer.normalize("\t User@Example.com \r\n")).isEqualTo("user@example.com");
    }

    @Test
    void keepsInnerCharactersUnchanged() {
        assertThat(normalizer.normalize("First.Last+Tag@Sub.Example.com"))
                .isEqualTo("first.last+tag@sub.example.com");
    }

    @Test
    void ignoresTheDefaultLocale() {
        Locale original = Locale.getDefault();
        try {
            // In the Turkish locale, "I".toLowerCase() gives a dotless "ı"; Locale.ROOT must not.
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertThat(normalizer.normalize("TITLE@EXAMPLE.COM")).isEqualTo("title@example.com");
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    void isIdempotent() {
        String once = normalizer.normalize("  Mixed.Case@Example.COM ");
        assertThat(normalizer.normalize(once)).isEqualTo(once);
    }

    @Test
    void rejectsNull() {
        assertThatNullPointerException().isThrownBy(() -> normalizer.normalize(null));
    }
}
