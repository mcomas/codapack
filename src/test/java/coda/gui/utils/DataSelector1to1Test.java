package coda.gui.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Dimension;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import javax.swing.DefaultListModel;
import javax.swing.JComboBox;

import org.junit.jupiter.api.Test;

import coda.DataFrame;
import coda.Variable;

/**
 * Checks the variable selector used by dialogs such as the ternary plot.
 * Only Swing components are created, no windows, so it runs headless.
 */
class DataSelector1to1Test {

    private static DataFrame petrafmLike() {
        DataFrame df = new DataFrame();
        df.addData("A", new double[] { 1, 2, 3 });
        df.addData("F", new double[] { 4, 5, 6 });
        df.addData("M", new double[] { 7, 8, 9 });
        df.addData("group", new Variable("group", new String[] { "calc", "thol", "thol" }));
        return df;
    }

    @SuppressWarnings("unchecked")
    private static JComboBox<String> groupBox(DataSelector1to1 ds) throws Exception {
        Field f = DataSelector1to1.class.getDeclaredField("var_group");
        f.setAccessible(true);
        return (JComboBox<String>) f.get(ds);
    }

    private static void reset(DataSelector1to1 ds) throws Exception {
        Method m = DataSelector1to1.class.getDeclaredMethod("resetActionPerformed",
                java.awt.event.ActionEvent.class);
        m.setAccessible(true);
        m.invoke(ds, (Object) null);
    }

    @Test
    void resetDoesNotDuplicateGroups() throws Exception {
        DataSelector1to1 ds = new DataSelector1to1(petrafmLike(), true);
        assertEquals(2, groupBox(ds).getItemCount());
        ds.setSelectedGroup("group");
        reset(ds);
        reset(ds);
        JComboBox<String> box = groupBox(ds);
        assertEquals(2, box.getItemCount());
        assertEquals("", box.getItemAt(0));
        assertEquals("group", box.getItemAt(1));
        assertEquals(null, ds.getSelectedGroup());
    }

    @Test
    void sizeDoesNotDependOnSelection() throws Exception {
        DataSelector1to1 ds = new DataSelector1to1(petrafmLike(), true);
        Dimension before = ds.getPreferredSize();
        DefaultListModel<String> selected = new DefaultListModel<>();
        selected.addElement("A");
        selected.addElement("F");
        selected.addElement("M");
        ds.setSelectedData(selected);
        ((DefaultListModel<?>) ds.getAvailableData()).clear();
        assertEquals(before, ds.getPreferredSize());
    }
}
