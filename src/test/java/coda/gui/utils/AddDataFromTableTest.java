package coda.gui.utils;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import coda.DataFrame;
import java.util.List;
import org.junit.jupiter.api.Test;

class AddDataFromTableTest {
    private static final String[] ABC = { "a", "b", "c" };

    private static DataFrame table(double... a) {
        DataFrame table = new DataFrame("t");
        table.addData("a", a);
        double[] b = new double[a.length];
        java.util.Arrays.fill(b, 2);
        table.addData("b", b);
        table.addData("c", b.clone());
        return table;
    }

    @Test
    void keepsVariableOrderAndSkipsInvalidRows() {
        AddDataFromTable.Selection selection = AddDataFromTable.read(
                table(1, 0, 3, Double.NaN, -1), new String[] { "b", "a", "c" }, false);
        assertArrayEquals(new double[] { 2, 2 }, selection.data[0]);
        assertArrayEquals(new double[] { 1, 3 }, selection.data[1]);
        assertEquals(List.of(2, 4, 5), selection.ignoredRows);
    }

    @Test
    void connectedRowsMustAllBeValidAndAtLeastTwo() {
        assertThrows(IllegalArgumentException.class, () -> AddDataFromTable.read(table(1, 0, 3), ABC, true));
        assertThrows(IllegalArgumentException.class, () -> AddDataFromTable.read(table(1), ABC, true));
        assertEquals(2, AddDataFromTable.read(table(1, 3), ABC, true).data[0].length);
    }

    @Test
    void rejectsUnusableSelections() {
        assertThrows(IllegalArgumentException.class,
                () -> AddDataFromTable.read(table(1), new String[] { "a", "b" }, false));
        assertThrows(IllegalArgumentException.class, () -> AddDataFromTable.read(table(0, 0), ABC, false));
        DataFrame uneven = table(1, 2);
        uneven.addData("d", new double[] { 1 });
        assertThrows(IllegalArgumentException.class,
                () -> AddDataFromTable.read(uneven, new String[] { "a", "b", "d" }, false));
    }

    @Test
    void describesTheAssignmentToVertices() {
        assertEquals("X \u2190 a    Y \u2190 b    Z \u2190 ?",
                AddDataFromTable.describeMapping(new String[] { "X", "Y", "Z" }, new String[] { "a", "b" }));
    }
}
