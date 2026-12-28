package art.galushko.deregex.internal.limits

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigInteger

class SaturatingMathTest {
    private val interesting = listOf(
        0UL, 1UL, 2UL, 3UL, 0xFFFF_FFFFUL, 0x1_0000_0000UL, 0x1_0000_0001UL,
        0x7FFF_FFFF_FFFF_FFFFUL, 0x8000_0000_0000_0000UL, ULong.MAX_VALUE - 1UL, ULong.MAX_VALUE,
    )

    @Test
    fun sumsAndProductsStopAtTheLargestValue() {
        for (left in interesting) {
            for (right in interesting) {
                val sum = left.toBigInteger() + right.toBigInteger()
                val product = left.toBigInteger() * right.toBigInteger()

                assertThat((left saturatingPlus right).toBigInteger()).describedAs("$left + $right").isEqualTo(sum.min(LARGEST))
                assertThat((left saturatingTimes right).toBigInteger()).describedAs("$left * $right").isEqualTo(product.min(LARGEST))
            }
        }
    }

    private fun ULong.toBigInteger(): BigInteger = BigInteger(toString())

    private companion object {
        val LARGEST: BigInteger = BigInteger.TWO.pow(64) - BigInteger.ONE
    }
}
