package coda.gui.utils;

import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import javax.swing.JScrollPane;
import javax.swing.JTable;

/** Shared sizing for the classic and R-based sequential binary partition editors. */
public final class PartitionTableLayout {
    private PartitionTableLayout() { }

    public static JScrollPane scrollPane(BinaryPartitionTable table, int[] order, String[] variables) {
        float size = Math.max(table.getFont().getSize2D(), table.getTableHeader().getFont().getSize2D());
        table.setFont(table.getFont().deriveFont(size));
        FontMetrics metrics = table.getFontMetrics(table.getFont());
        int height = Math.max(metrics.getHeight(),
                table.getFontMetrics(table.getFont().deriveFont(Font.BOLD, size)).getHeight());
        table.setRowHeight(Math.max(20, height + 4));
        int columnWidth = Math.max(40, metrics.stringWidth("100") + 12);
        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(columnWidth);
        }
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setEnabled(false);
        BinaryPartitionRowHeaders rows = new BinaryPartitionRowHeaders(table, order, variables, table.getRowHeight());
        double scale = Math.max(1.0, size / 12.0);
        table.setPreferredScrollableViewportSize(new Dimension(
                Math.min(table.getPreferredSize().width, (int)Math.round(640 * scale)),
                Math.min(table.getPreferredSize().height, (int)Math.round(360 * scale))));
        JScrollPane scroll = new JScrollPane(table);
        scroll.setRowHeaderView(rows);
        scroll.setCorner(JScrollPane.UPPER_LEFT_CORNER, rows.getTableHeader());
        return scroll;
    }
}
