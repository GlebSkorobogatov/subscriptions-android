package com.glebskorobogatov.subscriptiontracker.ui.finance

import com.glebskorobogatov.subscriptiontracker.domain.forecast.ExactKopecks
import java.math.BigInteger
import org.junit.Assert.*
import org.junit.Test

class RankingBarTest {
    @Test fun roundedZerosStillHaveDistinctExactRelativeWidths() {
        val larger = ExactKopecks.of(BigInteger.ONE, BigInteger.valueOf(3))
        val smaller = ExactKopecks.of(BigInteger.ONE, BigInteger.valueOf(6))
        val total = larger + smaller
        assertEquals(0L, larger.roundedMinor())
        assertEquals(0L, smaller.roundedMinor())
        assertEquals(2.0 / 3.0, rankingShare(larger, total)!!.toDouble(), 0.000001)
        assertEquals(1.0 / 3.0, rankingShare(smaller, total)!!.toDouble(), 0.000001)
        assertEquals(rankingShare(smaller, total), rankingShare(smaller.monthly(), total.monthly()))
    }

    @Test fun ratioRemainsFiniteWhenIndividualRationalTermsWouldOverflowFloatingPoint() {
        val huge = BigInteger.TEN.pow(400)
        val total = ExactKopecks.of(huge + BigInteger.ONE, huge)
        val smaller = ExactKopecks.of(huge + BigInteger.ONE, huge * BigInteger.TWO)
        assertEquals(0.5, rankingShare(smaller, total)!!.toDouble(), 0.0)
        assertEquals(0.0, rankingShare(ExactKopecks.ZERO, total)!!.toDouble(), 0.0)
        assertNull(rankingShare(ExactKopecks.ZERO, ExactKopecks.ZERO))
    }

    @Test fun singleSubscriptionUsesTheFullTrack() {
        val amount = ExactKopecks.of(BigInteger.TEN, BigInteger.valueOf(3))
        assertEquals(1.0, rankingShare(amount, amount)!!.toDouble(), 0.0)
    }
}
