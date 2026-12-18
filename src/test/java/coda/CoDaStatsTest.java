package coda;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Checks the compositional operations implemented in Java. Reference values
 * were computed in R with coda.base 1.0 (coordinates, sbp_basis and the
 * Aitchison distance) for the same compositions.
 */
class CoDaStatsTest {

    private static final double EPS = 1e-12;

    // Two compositions, stored as CoDaStats expects: [parts][observations].
    private static double[][] sample() {
        return new double[][] { { 1, 2 }, { 2, 3 }, { 4, 1 }, { 8, 5 } };
    }

    private static double[] column(double[][] x, int j) {
        double[] c = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            c[i] = x[i][j];
        }
        return c;
    }

    private static double[][] closeColumns(double[][] x) {
        double[][] closed = new double[x.length][x[0].length];
        for (int j = 0; j < x[0].length; j++) {
            double total = 0;
            for (double[] row : x) {
                total += row[j];
            }
            for (int i = 0; i < x.length; i++) {
                closed[i][j] = x[i][j] / total;
            }
        }
        return closed;
    }

    @Test
    void closureSumsToOne() {
        assertArrayEquals(new double[] { 0.1, 0.2, 0.3, 0.4 },
                CoDaStats.closure(new double[] { 1, 2, 3, 4 }), EPS);
        assertArrayEquals(new double[] { 10, 20, 30, 40 },
                CoDaStats.closure(new double[] { 1, 2, 3, 4 }, 100), EPS);
    }

    @Test
    void clrHasZeroSumAndKnownValues() {
        double[] clr = CoDaStats.clr(new double[] { 1, 2, 4, 8 });
        double log2 = Math.log(2);
        assertArrayEquals(new double[] { -1.5 * log2, -0.5 * log2, 0.5 * log2, 1.5 * log2 }, clr, EPS);
        assertEquals(0, clr[0] + clr[1] + clr[2] + clr[3], EPS);
    }

    @Test
    void clrIsScaleInvariant() {
        assertArrayEquals(CoDaStats.clr(new double[] { 1, 2, 4, 8 }),
                CoDaStats.clr(new double[] { 10, 20, 40, 80 }), EPS);
    }

    @Test
    void clrInverseRecoversClosedComposition() {
        double[] x = { 1, 2, 4, 8 };
        double[] back = CoDaStats.transformCLRRaw(CoDaStats.transformRawCLR(x));
        assertArrayEquals(CoDaStats.closure(x.clone()), back, EPS);
    }

    @Test
    void defaultPartitionForFourParts() {
        int[][] expected = { { 1, 1, -1, -1 }, { 1, -1, 0, 0 }, { 0, 0, 1, -1 } };
        assertArrayEquals(expected, CoDaStats.defaultPartition(4));
    }

    @Test
    void ilrMatchesCodaBase() {
        // coda.base::coordinates(x, coda.base::sbp_basis(t(P)))
        double[][] expected = {
                { -1.3862943611198906, 0.0911607783969773 },
                { -0.490129071734274, -0.286707127477820 },
                { -0.490129071734274, -1.138044461780873 } };
        double[][] ilr = CoDaStats.transformRawILR(sample(), CoDaStats.defaultPartition(4));
        for (int i = 0; i < expected.length; i++) {
            assertArrayEquals(expected[i], ilr[i], 1e-12);
        }
    }

    @Test
    void ilrInverseRecoversClosedComposition() {
        int[][] partition = CoDaStats.defaultPartition(4);
        double[][] x = sample();
        double[][] back = closeColumns(
                CoDaStats.transformILRRaw(CoDaStats.transformRawILR(x, partition), partition));
        double[][] closed = closeColumns(x);
        for (int i = 0; i < x.length; i++) {
            assertArrayEquals(closed[i], back[i], EPS);
        }
    }

    @Test
    void alrInverseRecoversClosedComposition() {
        double[][] x = sample();
        double[][] back = closeColumns(CoDaStats.transformALRRaw(CoDaStats.transformRawALR(x)));
        double[][] closed = closeColumns(x);
        for (int i = 0; i < x.length; i++) {
            assertArrayEquals(closed[i], back[i], EPS);
        }
    }

    @Test
    void aitchisonDistanceMatchesCodaBase() {
        // coda.base::dist(x, method = "aitchison")
        double d = CoDaStats.distanceAitchison(column(sample(), 0), column(sample(), 1));
        assertEquals(1.6260530524399, d, 1e-12);
    }

    @Test
    void centerIsClosedGeometricMean() {
        assertArrayEquals(
                new double[] { 0.116030813410467, 0.200971264070473, 0.164092349978264, 0.518905572540796 },
                CoDaStats.center(sample()), 1e-12);
    }

    @Test
    void totalVarianceUsesDivisorN() {
        // R: sum of the variances of the clr coordinates is 1.32202426467456
        // with divisor n - 1; CoDaPack divides by n, here n = 2.
        double totalVariance = CoDaStats.totalVariance(CoDaStats.variationArray(sample()));
        assertEquals(1.32202426467456 / 2, totalVariance, 1e-12);
    }

    @Test
    void perturbationAndPoweringAreComponentwise() {
        assertArrayEquals(new double[] { 2, 6, 4 },
                CoDaStats.perturbation(new double[] { 1, 2, 4 }, new double[] { 2, 3, 1 }), EPS);
        double[] powered = CoDaStats.powering(new double[] { 1, 2, 4 }, 2);
        assertArrayEquals(CoDaStats.closure(new double[] { 1, 4, 16 }), CoDaStats.closure(powered.clone()), EPS);
    }

    @Test
    void perturbationByInverseIsIdentityInTheSimplex() {
        double[] x = { 1, 2, 4, 8 };
        double[] p = { 2, 3, 1, 5 };
        double[] inverse = { 1 / 2.0, 1 / 3.0, 1.0, 1 / 5.0 };
        double[] back = CoDaStats.perturbation(CoDaStats.perturbation(x, p), inverse);
        assertArrayEquals(CoDaStats.closure(x.clone()), CoDaStats.closure(back), EPS);
    }
}
