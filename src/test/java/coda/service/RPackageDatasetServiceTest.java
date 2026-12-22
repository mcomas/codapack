package coda.service;

import coda.DataFrame;
import coda.NonAvailable;
import coda.Variable;
import coda.Zero;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RPackageDatasetServiceTest {
    @Test void limitsAttachOnlyToTheirZerosAndLeaveOtherValuesUntouched() throws Exception {
        Variable data = new Variable("A", new double[]{0, 3.5, Double.NaN, 0});
        RPackageDatasetService.applyDetectionLimits(data, new double[]{1.25, 0, 0, 0});
        assertEquals(1.25, ((Zero)data.get(0)).detection);
        assertEquals(3.5, data.get(1).getValue());
        assertInstanceOf(NonAvailable.class, data.get(2));
        assertTrue(Double.isNaN(((Zero)data.get(3)).detection));
    }

    @Test void invalidLimitsCannotPartiallyChangeTheColumn() {
        for (double[] invalid : new double[][]{{1, -1}, {1, Double.NaN}, {1, Double.POSITIVE_INFINITY}, {1, 0, 0}}) {
            Variable data = new Variable("A", new double[]{0, 0});
            assertThrows(IOException.class, () -> RPackageDatasetService.applyDetectionLimits(data, invalid));
            assertTrue(Double.isNaN(((Zero)data.get(0)).detection));
        }
    }

    @Test void positiveLimitsCannotBeAttachedToMeasurementsOrMissingValues() {
        for (double value : new double[]{2, -2, Double.NaN}) {
            Variable data = new Variable("A", new double[]{value});
            assertThrows(IOException.class, () -> RPackageDatasetService.applyDetectionLimits(data, new double[]{1}));
        }
    }

    @Test void importedLimitsSurviveWorkspaceSerialization() throws Exception {
        Variable values = new Variable("Potassium", new double[]{1.68, 0});
        RPackageDatasetService.applyDetectionLimits(values, new double[]{0, 1.25});
        DataFrame original = new DataFrame("Water"); original.add(values);
        DataFrame restored = DataFrame.createFromJSON(original.toJSON());
        assertEquals(1.25, ((Zero)restored.get("Potassium").get(1)).detection);
        assertEquals("0 [1.25]", restored.get("Potassium").get(1).toString());
    }
}
