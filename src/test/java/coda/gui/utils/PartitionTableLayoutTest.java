package coda.gui.utils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PartitionTableLayoutTest {
    @ParameterizedTest
    @ValueSource(floats = { 12f, 20f, 22.5f, 26.667f })
    void partitionSymbolsAndVariableNamesFitAtEachFontSize(float size) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Map<String, Object> previous = new LinkedHashMap<>();
            Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 12).deriveFont(size);
            for (String key : List.of("Table.font", "TableHeader.font", "Label.font")) {
                previous.put(key, UIManager.get(key));
                UIManager.put(key, font);
            }
            try {
                for (int count : new int[] { 2, 5, 50 }) {
                    int[] order = new int[count];
                    boolean[] active = new boolean[count];
                    String[] names = new String[count];
                    Arrays.fill(active, true);
                    for (int i = 0; i < count; i++) {
                        order[i] = i;
                        names[i] = "Variable_" + (i + 1);
                    }
                    BinaryPartitionTable table = new BinaryPartitionTable(null, order, active, count);
                    JScrollPane scroll = PartitionTableLayout.scrollPane(table, order, names);
                    BinaryPartitionRowHeaders rows = (BinaryPartitionRowHeaders)scroll.getRowHeader().getView();
                    table.setSize(table.getPreferredSize());
                    rows.setSize(rows.getPreferredSize());
                    for (int row = 0; row < count; row++) {
                        Component symbol = table.prepareRenderer(table.getCellRenderer(row, 0), row, 0);
                        assertEquals(size, symbol.getFont().getSize2D());
                        assertTrue(symbol.getPreferredSize().height <= table.getRowHeight());
                        Component label = rows.prepareRenderer(rows.getCellRenderer(row, 0), row, 0);
                        assertTrue(label.getPreferredSize().height <= rows.getRowHeight());
                        assertTrue(label.getPreferredSize().width <= rows.getColumnModel().getColumn(0).getPreferredWidth());
                        assertEquals(table.getCellRect(row, 0, true).y, rows.getCellRect(row, 0, true).y);
                    }
                    Dimension viewport = table.getPreferredScrollableViewportSize();
                    if (count == 50) {
                        assertTrue(viewport.height < table.getPreferredSize().height,
                                "Large partitions must scroll instead of growing beyond the screen");
                        assertTrue(viewport.width < table.getPreferredSize().width);
                    }
                    table.setRowHeight(table.getRowHeight() + 10);
                    assertEquals(table.getRowHeight(), rows.getRowHeight());

                    // A larger viewport can expose blank space beneath the rows.
                    MouseEvent click = new MouseEvent(table, MouseEvent.MOUSE_CLICKED, 0, 0,
                            5, table.getPreferredSize().height + 5, 1, false);
                    assertDoesNotThrow(() -> table.mouseClicked(click));
                    table.mouseClicked(new MouseEvent(table, MouseEvent.MOUSE_CLICKED, 0, 0, 5, 5, 1, false));
                    assertEquals(BinaryPartitionSelect.Gr2, table.getValueAt(0, 0));
                    int rowHeight = table.getRowHeight();
                    int[][] partition = new int[count - 1][count];
                    Arrays.fill(partition[0], BinaryPartitionSelect.VGr1);
                    partition[0][0] = BinaryPartitionSelect.VGr2;
                    table.setNextStep(partition);
                    table.setPreviousStep(partition);
                    assertEquals(size, table.getFont().getSize2D());
                    assertEquals(rowHeight, table.getRowHeight(),
                            "Changing the SBP step must preserve the readable row height");
                }
            } finally {
                previous.forEach(UIManager::put);
            }
        });
    }
}
