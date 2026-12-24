package coda.gui.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import coda.DataFrame;
import coda.Variable;
import java.awt.Component;
import java.awt.Font;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.table.TableCellRenderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TablePanelScalingTest {
    @ParameterizedTest
    @CsvSource({ "12,12", "20,20", "22.5,22.5", "26.667,26.667", "12,22.5" })
    void cellsAndRowNumbersFitAtNormalAndEnlargedInterfaceSizes(float size, float headerSize) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Object oldTableFont = UIManager.get("Table.font");
            Object oldHeaderFont = UIManager.get("TableHeader.font");
            try {
                Font systemFont = new Font(Font.SANS_SERIF, Font.PLAIN, 12).deriveFont(size);
                UIManager.put("Table.font", systemFont);
                UIManager.put("TableHeader.font", systemFont.deriveFont(headerSize));
                TablePanel panel = new TablePanel(null);
                JTable table = panel.table;
                DataFrame data = new DataFrame("Example");
                data.add(new Variable("Value", new double[] { 12345.67, 45.6 }));
                data.add(new Variable("Group", new String[] { "North", "South" }));

                // Exercise the real model and renderer without opening the system
                // clipboard, which is not available in headless tests.
                Method setModel = TablePanel.class.getDeclaredMethod("setTableModel", DataFrame.class);
                setModel.setAccessible(true);
                setModel.invoke(panel, data);
                Constructor<?> renderer = Class.forName(TablePanel.class.getName() + "$DataRenderer")
                        .getDeclaredConstructor(TablePanel.class, DataFrame.class);
                renderer.setAccessible(true);
                table.setDefaultRenderer(Object.class, (TableCellRenderer)renderer.newInstance(panel, data));

                assertTrue(table.getFont().getSize2D() >= Math.max(size, headerSize),
                        "Data text must be at least as large as the interface font");
                if (size == 12f && headerSize == 12f) {
                    assertEquals(14f, table.getFont().getSize2D());
                    // Font metrics vary by platform; Windows can need taller
                    // rows even at the normal interface font size.
                    assertTrue(table.getRowHeight() >= 22,
                            "Normal rows must keep at least the original minimum height");
                    assertEquals(75, table.getColumnModel().getColumn(0).getPreferredWidth());
                }

                JLabel numeric = (JLabel)table.prepareRenderer(table.getCellRenderer(0, 0), 0, 0);
                assertEquals(table.getFont(), numeric.getFont());
                assertEquals(SwingConstants.RIGHT, numeric.getHorizontalAlignment());
                assertTrue(numeric.getPreferredSize().height <= table.getRowHeight());
                assertTrue(numeric.getPreferredSize().width
                        <= table.getColumnModel().getColumn(0).getPreferredWidth());

                table.setColumnSelectionInterval(0, 0);
                Component selected = table.prepareRenderer(table.getCellRenderer(0, 0), 0, 0);
                assertTrue(selected.getFont().isBold());
                assertEquals(table.getFont().getSize2D(), selected.getFont().getSize2D());
                assertTrue(selected.getPreferredSize().height <= table.getRowHeight());
                JLabel categorical = (JLabel)table.prepareRenderer(table.getCellRenderer(0, 1), 0, 1);
                assertEquals(table.getFont(), categorical.getFont());
                assertEquals(SwingConstants.LEFT, categorical.getHorizontalAlignment());

                RowNumberTable rows = (RowNumberTable)panel.scrollPane1.getRowHeader().getView();
                assertEquals(table.getRowHeight(), rows.getRowHeight());
                for (int row = 0; row < table.getRowCount(); row++) {
                    Component label = rows.prepareRenderer(rows.getCellRenderer(row, 0), row, 0);
                    assertTrue(label.getPreferredSize().height <= rows.getRowHeight(row));
                    assertEquals(table.getCellRect(row, 0, true).y, rows.getCellRect(row, 0, true).y);
                }
            } catch (ReflectiveOperationException | DataFrame.DataFrameException e) {
                throw new AssertionError(e);
            } finally {
                UIManager.put("Table.font", oldTableFont);
                UIManager.put("TableHeader.font", oldHeaderFont);
            }
        });
    }

    @Test
    void rowNumbersFollowLaterRowHeightChanges() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JTable main = new JTable(3, 1);
            RowNumberTable rows = new RowNumberTable(main);
            main.setRowHeight(40);
            assertEquals(40, rows.getRowHeight());
            assertEquals(main.getCellRect(2, 0, true).y, rows.getCellRect(2, 0, true).y);
        });
    }
}
