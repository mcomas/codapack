package coda.service;

import coda.DataFrame;
import coda.Variable;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CalculateVariablesServiceTest {
    @Test void outputNamesAreRequiredExplicitOrderedAndUnique() throws Exception {
        DataFrame frame = new DataFrame();
        frame.add(new Variable("existing", new double[] { 1, 2, 3 }));
        assertEquals(List.of("ratio", "group_label"), CalculateVariablesService.parseNames(" ratio , group_label ", frame));
        for (String invalid : new String[] { "", " ", ",one", "one,", "one,,two", "one,one", "one,existing" }) {
            assertThrows(IOException.class, () -> CalculateVariablesService.parseNames(invalid, frame), invalid);
        }
        assertEquals(List.of("new_name"), CalculateVariablesService.parseNames("new_name", frame));
        assertEquals(List.of("existing"), frame.getNames());
    }

    @Test void mixedResultsAreAddedTogetherAndListenersSeeTheWholeBatch() throws Exception {
        DataFrame frame = new DataFrame();
        frame.add(new Variable("source", new double[] { 1, 2, 3 }));
        AtomicInteger events = new AtomicInteger();
        frame.addDataFrameListener(data -> {
            assertTrue(data.containsKey("numeric"));
            assertTrue(data.containsKey("label"));
            events.incrementAndGet();
        });
        new CalculateVariablesService.Result(3, List.of(
                new Variable("numeric", new double[] { 2, 4, 6 }),
                new Variable("label", new String[] { "a", "b", "na" }))).addTo(frame);
        assertEquals(List.of("source", "numeric", "label"), frame.getNames());
        assertEquals(1, events.get());
        assertTrue(frame.get("label").isText());
    }

    @Test void lateNameConflictsCannotPartiallyImportEarlierColumns() throws Exception {
        DataFrame frame = new DataFrame();
        frame.add(new Variable("source", new double[] { 1, 2, 3 }));
        var result = new CalculateVariablesService.Result(3, List.of(
                new Variable("first", new double[] { 1, 2, 3 }),
                new Variable("second", new double[] { 4, 5, 6 })));
        frame.add(new Variable("second", new double[] { 7, 8, 9 }));
        assertThrows(IOException.class, () -> result.addTo(frame));
        assertFalse(frame.containsKey("first"));
        assertArrayEquals(new double[] { 7, 8, 9 }, frame.get("second").getNumericalData());
        assertEquals(List.of("source", "second"), frame.getNames());
    }

    @Test void duplicateBatchNamesAndInvalidLengthsCannotChangeTheTable() throws Exception {
        DataFrame frame = new DataFrame();
        frame.add(new Variable("source", new double[] { 1, 2, 3 }));
        var duplicate = new CalculateVariablesService.Result(3, List.of(
                new Variable("same", new double[] { 1, 2, 3 }), new Variable("same", new double[] { 4, 5, 6 })));
        assertThrows(IOException.class, () -> duplicate.addTo(frame));
        var badLength = new CalculateVariablesService.Result(3, List.of(
                new Variable("first", new double[] { 1, 2, 3 }), new Variable("short", new double[] { 1, 2 })));
        assertThrows(IOException.class, () -> badLength.addTo(frame));
        frame.get("source").add(new coda.Numeric(4.0));
        var stale = new CalculateVariablesService.Result(3, List.of(new Variable("stale", new double[] { 1, 2, 3 })));
        assertThrows(IOException.class, () -> stale.addTo(frame));
        assertEquals(List.of("source"), frame.getNames());
    }
}
