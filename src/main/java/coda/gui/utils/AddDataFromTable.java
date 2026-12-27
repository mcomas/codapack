/**	
 *	Copyright 2011-2016 Marc Comas - Santiago Thió
 *
 *	This file is part of CoDaPack.
 *
 *  CoDaPack is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  CoDaPack is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with CoDaPack.  If not, see <http://www.gnu.org/licenses/>.
 */

package coda.gui.utils;

import coda.DataFrame;
import coda.gui.menu.CoDaPackDialog;
import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;

/**
 * Modal dialog to pick the parts of a composition from any of the open tables.
 * It is the counterpart of {@link AddDataManually}: after being closed,
 * {@link #data} is null if the user cancelled.
 */
public class AddDataFromTable extends CoDaPackDialog{
    public static final long serialVersionUID = 1L;

    private static final int MAX_LISTED_ROWS = 20;

    /** Selected values, as data[variable][row]. */
    public double[][] data = null;
    /** Origin of the values, as "table: a, b, c". */
    public String source = null;

    private final List<DataFrame> tables;
    private final String[] vertices;
    private final boolean connected;
    private final JComboBox<String> tableSelector = new JComboBox<String>();
    private final DataSelector1to1 selector;
    private final JLabel mapping = new JLabel();

    /**
     * @param tables open tables, at least one
     * @param initial table initially shown
     * @param vertices names of the vertices the variables are assigned to
     * @param connected whether the rows are joined by lines, so that none of
     *        them can be skipped
     */
    public AddDataFromTable(Dialog owner, List<DataFrame> tables, DataFrame initial,
            String[] vertices, boolean connected){
        super(owner, "Add data from table");
        this.tables = tables;
        this.vertices = vertices;
        this.connected = connected;

        // Tables are handled by position: DataFrame.equals compares contents.
        int selected = 0;
        for(int i=0;i<tables.size();i++){
            tableSelector.addItem(tables.get(i).getName());
            if(tables.get(i) == initial) selected = i;
        }
        tableSelector.setSelectedIndex(selected);
        selector = new DataSelector1to1(tables.get(selected), false);
        selector.addSelectionListener(this::updateMapping);
        tableSelector.addActionListener(evt -> {
            DataFrame table = getTable();
            selector.updateDataLists(table);
            selector.setDataLists(table);
        });

        JPanel north = new JPanel(new FlowLayout(FlowLayout.LEFT));
        north.add(new JLabel("Table:"));
        north.add(tableSelector);

        JPanel buttons = new JPanel();
        JButton accept = new JButton("Accept");
        accept.addActionListener(evt -> acceptButton());
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(evt -> dispose());
        buttons.add(accept);
        buttons.add(cancel);

        mapping.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        JPanel south = new JPanel(new BorderLayout());
        south.add(mapping, BorderLayout.NORTH);
        south.add(buttons, BorderLayout.SOUTH);

        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(north, BorderLayout.NORTH);
        getContentPane().add(selector, BorderLayout.CENTER);
        getContentPane().add(south, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(accept);

        updateMapping();
        setModal(true);
        pack();
        setLocationRelativeTo(owner);
    }

    private DataFrame getTable(){
        return tables.get(tableSelector.getSelectedIndex());
    }

    private void updateMapping(){
        mapping.setText(describeMapping(vertices, selector.getSelectedData()));
    }

    private void acceptButton(){
        String[] names = selector.getSelectedData();
        try{
            Selection selection = read(getTable(), names, connected);
            if(!selection.ignoredRows.isEmpty())
                JOptionPane.showMessageDialog(this, "Rows ignored because of zero, negative or missing values:\n"
                        + listRows(selection.ignoredRows));
            data = selection.data;
            source = getTable().getName() + ": " + String.join(", ", names);
            dispose();
        }catch(IllegalArgumentException e){
            JOptionPane.showMessageDialog(this, e.getMessage(), getTitle(), JOptionPane.WARNING_MESSAGE);
        }
    }

    static String describeMapping(String[] vertices, String[] names){
        StringBuilder text = new StringBuilder();
        for(int i=0;i<vertices.length;i++){
            if(i > 0) text.append("    ");
            text.append(vertices[i]).append(" \u2190 ").append(i < names.length ? names[i] : "?");
        }
        if(names.length > vertices.length)
            text.append("    (select only ").append(vertices.length).append(" variables)");
        return text.toString();
    }

    static class Selection{
        double[][] data;
        /** Skipped rows, starting at 1. */
        List<Integer> ignoredRows = new ArrayList<Integer>();
    }

    /**
     * Reads a three-part composition.
     *
     * @throws IllegalArgumentException with a message for the user if the
     *         selection can not be plotted
     */
    static Selection read(DataFrame table, String[] names, boolean connected){
        if(names.length != 3)
            throw new IllegalArgumentException("Select exactly three variables.");
        for(String name : names)
            if(table.get(name).size() != table.get(names[0]).size())
                throw new IllegalArgumentException("The selected variables have different lengths.");

        Selection selection = new Selection();
        boolean[] valid = table.getValidCompositions(names);
        for(int i=0;i<valid.length;i++)
            if(!valid[i]) selection.ignoredRows.add(i+1);

        int rows = valid.length - selection.ignoredRows.size();
        if(rows == 0)
            throw new IllegalArgumentException("There are no rows with three positive values.");
        if(connected && !selection.ignoredRows.isEmpty())
            throw new IllegalArgumentException(
                    "Rows are joined in order, so all of them need three positive values. Check rows:\n"
                    + listRows(selection.ignoredRows));
        if(connected && rows < 2)
            throw new IllegalArgumentException("At least two rows are needed.");

        selection.data = table.getNumericalData(names, valid);
        return selection;
    }

    private static String listRows(List<Integer> rows){
        StringBuilder text = new StringBuilder();
        for(int i=0;i<rows.size() && i<MAX_LISTED_ROWS;i++)
            text.append(i > 0 ? ", " : "").append(rows.get(i));
        if(rows.size() > MAX_LISTED_ROWS)
            text.append("... (").append(rows.size()).append(" rows)");
        return text.toString();
    }
}
