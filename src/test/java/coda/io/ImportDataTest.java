package coda.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import coda.DataFrame;
import coda.NonAvailable;
import coda.Numeric;
import coda.Variable;
import coda.Zero;

/**
 * Checks how text files with zeros, values below the detection limit and
 * missing values are imported.
 */
class ImportDataTest {

    private static final double EPS = 1e-12;

    @TempDir
    Path dir;

    @AfterEach
    void restoreDefaults() {
        ImportData.NON_AVAILABLE = "NA";
        ImportData.NON_DETECTED = "<";
        ImportData.separator = ';';
        ImportData.header = true;
    }

    private DataFrame importCsv(String content) throws IOException {
        Path file = dir.resolve("data.csv");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return ImportData.importText(file.toString());
    }

    private static double detection(Variable v, int i) {
        assertInstanceOf(Zero.class, v.get(i));
        return ((Zero) v.get(i)).detection;
    }

    @Test
    void readsDetectionLimitsWithDefaultLabel() throws IOException {
        DataFrame df = importCsv("a;b\n1.5;<0.5\n0;<0,2\n2;< 0.1\n3;NA\n");
        Variable a = df.get("a");
        Variable b = df.get("b");
        assertFalse(b.isText());
        assertEquals(0.5, detection(b, 0), EPS);
        assertEquals(0.2, detection(b, 1), EPS);
        assertEquals(0.1, detection(b, 2), EPS);
        assertInstanceOf(NonAvailable.class, b.get(3));
        // A numeric zero is a zero with unknown detection limit.
        assertTrue(Double.isNaN(detection(a, 1)));
    }

    @Test
    void readsDetectionLimitsWithLongerLabel() throws IOException {
        ImportData.NON_DETECTED = "ND";
        DataFrame df = importCsv("a;b\n1;ND0.5\n2;ND 0,25\n3;4\n");
        Variable b = df.get("b");
        assertFalse(b.isText());
        assertEquals(0.5, detection(b, 0), EPS);
        assertEquals(0.25, detection(b, 1), EPS);
        assertEquals(4.0, ((Numeric) b.get(2)).getValue(), EPS);
    }

    @Test
    void labelWithoutValidLimitIsZeroWithUnknownLimit() throws IOException {
        DataFrame df = importCsv("a;b\n1;<\n2;<dl\n3;<-1\n4;5\n");
        Variable b = df.get("b");
        assertFalse(b.isText());
        assertTrue(Double.isNaN(detection(b, 0)));
        assertTrue(Double.isNaN(detection(b, 1)));
        assertTrue(Double.isNaN(detection(b, 2)));
    }

    @Test
    void headerlessImportIncludesTheFirstRowAndReleasesTheFile() throws IOException {
        ImportData.header = false;
        DataFrame df = importCsv("1;2\n3;4\n");
        assertEquals(2, df.getMaxVariableLength());
        assertEquals(1.0, ((Numeric) df.get("Var1").get(0)).getValue(), EPS);
        assertEquals(4.0, ((Numeric) df.get("Var2").get(1)).getValue(), EPS);
        // Windows forbids deletion while either pass still holds the CSV open.
        Files.delete(dir.resolve("data.csv"));
    }

    @Test
    void parseNonDetectedUsesTheWholeLabel() {
        assertEquals(0.5, ImportData.parseNonDetected("<0.5", "<").detection, EPS);
        assertEquals(0.5, ImportData.parseNonDetected("<DL0.5", "<DL").detection, EPS);
        assertTrue(Double.isNaN(ImportData.parseNonDetected("<DL", "<DL").detection));
        assertFalse(ImportData.isNonDetected("<0.5", ""));
        assertFalse(ImportData.isNonDetected("<0.5", null));
    }
}
