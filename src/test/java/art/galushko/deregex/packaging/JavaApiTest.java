package art.galushko.deregex.packaging;

import art.galushko.deregex.Cardinality;
import art.galushko.deregex.CardinalityUnknownReason;
import art.galushko.deregex.CharOrdering;
import art.galushko.deregex.CharUniverse;
import art.galushko.deregex.Deregex;
import art.galushko.deregex.MatchMode;
import art.galushko.deregex.RegexDialect;
import art.galushko.deregex.RegexGenerationException;
import art.galushko.deregex.RegexLimitExceededException;
import art.galushko.deregex.RegexOptions;
import art.galushko.deregex.RegexSyntaxException;
import art.galushko.deregex.SelectionMode;
import art.galushko.deregex.UnsatisfiablePatternException;
import art.galushko.deregex.UnsupportedRegexFeatureException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The public API as Java code uses it, from another package. */
class JavaApiTest {
    private static final String CODE = "^[A-Z]{2}-[0-9]{2}$";

    @Test
    void valuesAreGenerated() {
        Deregex generator = Deregex.compile(CODE);

        assertThat(generator.getPattern()).isEqualTo(CODE);
        assertThat(generator.getOptions()).isEqualTo(RegexOptions.DEFAULT);
        assertThat(generator.getMinLength()).isEqualTo(5);
        assertThat(generator.getMaxLength()).isEqualTo(5);
        assertThat(generator.estimatedMemoryBytes()).isPositive();
        assertThat(generator.generate()).isEqualTo("AA-00");
        assertThat(generator.generateOrNull()).isEqualTo("AA-00");
        assertThat(generator.generateAt(1L)).isEqualTo("AA-01");
        assertThat(generator.generateNonMatching()).isEqualTo("aaaaa");
        assertThat(generator.generateNonMatchingOrNull()).isEqualTo("aaaaa");
        assertThat(generator.cardinality()).isEqualTo(new Cardinality.Exact(BigInteger.valueOf(67_600L)));
    }

    @Test
    void lengthsAreOptional() {
        Deregex generator = Deregex.compile("a{1,4}");

        assertThat(generator.withLength().generate()).isEqualTo("a");
        assertThat(generator.withLength(2).generate()).isEqualTo("aa");
        assertThat(generator.withLength(null, 3).getMaxLength()).isEqualTo(3);
        Deregex empty = generator.withLength(5, 6);
        assertThat(empty.getMinLength()).isNull();
        assertThat(empty.getMaxLength()).isNull();
        assertThat(empty.generateOrNull()).isNull();
    }

    @Test
    void valuesAreIterated() {
        Iterator<String> iterator = Deregex.compile("a|b", RegexOptions.DEFAULT).values().iterator();

        List<String> values = new ArrayList<>();
        iterator.forEachRemaining(values::add);

        assertThat(values).containsExactly("a", "b");
        assertThatThrownBy(iterator::next).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void optionsAreBuilt() {
        RegexOptions options = RegexOptions.builder()
            .dialect(RegexDialect.ECMA_262)
            .matchMode(MatchMode.FULL)
            .charUniverse(CharUniverse.ofChars("0123456789"))
            .charOrdering(CharOrdering.CODE_POINT)
            .selection(new SelectionMode.Random(42L))
            .customSpaceChars(" \t")
            .maxPatternLength(4_096)
            .maxOutputLength(256)
            .maxStates(1_024)
            .build();

        assertThat(options.getDialect()).isEqualTo(RegexDialect.ECMA_262);
        assertThat(options.getMatchMode()).isEqualTo(MatchMode.FULL);
        assertThat(options.getCharUniverse()).isEqualTo(CharUniverse.ofChars("0123456789"));
        assertThat(options.getCharOrdering()).isEqualTo(CharOrdering.CODE_POINT);
        assertThat(options.getSelection()).isEqualTo(new SelectionMode.Random(42L));
        assertThat(options.getCustomSpaceChars()).isEqualTo(" \t");
        assertThat(options.getMaxPatternLength()).isEqualTo(4_096);
        assertThat(options.getMaxOutputLength()).isEqualTo(256);
        assertThat(options.getMaxStates()).isEqualTo(1_024);
        RegexOptions sequential = options.toBuilder().selection(SelectionMode.Sequential.INSTANCE).build();
        assertThat(sequential.getSelection()).isSameAs(SelectionMode.Sequential.INSTANCE);
        assertThat(RegexOptions.ecma262Builder().build()).isEqualTo(RegexOptions.ECMA_262);
    }

    @Test
    void universesAreConstants() {
        assertThat(List.of(
            CharUniverse.ASCII,
            CharUniverse.ASCII_PRINTABLE,
            CharUniverse.LATIN_1_PRINTABLE,
            CharUniverse.BMP,
            CharUniverse.UNICODE
        )).doesNotHaveDuplicates();
    }

    /** The type is sealed, so a switch needs no default branch. */
    @Test
    void everyCardinalityIsHandled() {
        List<Cardinality> counts = List.of(
            new Cardinality.Exact(BigInteger.TEN),
            new Cardinality.ExceedsLimit(4_097),
            new Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED)
        );

        List<String> descriptions = new ArrayList<>();
        for (Cardinality cardinality : counts) {
            descriptions.add(switch (cardinality) {
                case Cardinality.Exact exact -> "exactly " + exact.getCount();
                case Cardinality.ExceedsLimit exceeds -> "at least " + exceeds.getMinBitLength() + " bits";
                case Cardinality.Unknown unknown -> "unknown, " + unknown.getReason();
            });
        }

        assertThat(descriptions).containsExactly("exactly 10", "at least 4097 bits", "unknown, STATE_LIMIT_EXCEEDED");
        assertThat(counts.get(0).exactIntOrNull()).isEqualTo(10);
        assertThat(counts.get(1).saturatedLongOrNull()).isEqualTo(Long.MAX_VALUE);
        assertThat(counts.get(2).exactOrNull()).isNull();
    }

    /** The common type is sealed as well. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ' ', value = {
        "[z-a] syntax,1",
        "(a)\\1 unsupported,3",
        "abcdef limit,patternLength,5",
        "[^\\s\\S] unsatisfiable",
    })
    void everyFailureHasItsOwnType(String pattern, String expected) {
        RegexOptions options = RegexOptions.builder().maxPatternLength(expected.startsWith("limit") ? 5 : 100).build();
        String failure;
        try {
            failure = Deregex.compile(pattern, options).generate();
        } catch (RegexGenerationException e) {
            assertThat(e.getPattern()).isEqualTo(pattern);
            failure = switch (e) {
                case RegexSyntaxException syntax -> "syntax," + syntax.getIndex();
                case UnsupportedRegexFeatureException unsupported -> "unsupported," + unsupported.getIndex();
                case RegexLimitExceededException limit -> "limit," + limit.getLimitName() + "," + limit.getLimit();
                case UnsatisfiablePatternException unsatisfiable -> "unsatisfiable";
            };
        }

        assertThat(failure).isEqualTo(expected);
    }
}
