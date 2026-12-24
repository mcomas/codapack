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

/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package coda.gui;

import coda.gui.utils.WindowPlacement;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Image;
import java.awt.event.KeyEvent;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JTextField;
import javax.swing.KeyStroke;

/** Application information and credits, using the desktop's font and theme. */
public class CoDaPackAbout extends JDialog {
    private static final long serialVersionUID = 1L;

    public CoDaPackAbout(JFrame mainApplication) {
        super(mainApplication, "About CoDaPack");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel information = createInformationPanel();
        JScrollPane scroll = new JScrollPane(information);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(information.getFontMetrics(information.getFont()).getHeight());

        JButton close = new JButton("Close");
        close.addActionListener(event -> dispose());
        int padding = Math.round(close.getFont().getSize2D());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actions.setBorder(BorderFactory.createEmptyBorder(0, padding, padding, padding));
        actions.add(close);

        JPanel content = new JPanel(new BorderLayout());
        content.add(scroll, BorderLayout.CENTER);
        content.add(actions, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(close);
        getRootPane().registerKeyboardAction(event -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        WindowPlacement.fitToContents(this, mainApplication);
        WindowPlacement.centerOn(this, mainApplication);
    }

    static JPanel createInformationPanel() {
        Font font = new JLabel().getFont();
        int gap = Math.max(6, Math.round(font.getSize2D() / 2));
        int padding = gap * 3;
        JPanel information = new JPanel();
        information.setLayout(new BoxLayout(information, BoxLayout.PAGE_AXIS));
        information.setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));

        JPanel heading = new JPanel(new BorderLayout(gap * 2, 0));
        ImageIcon logo = new ImageIcon(CoDaPackAbout.class.getResource("/logoL.png"));
        int iconSize = Math.round(font.getSize2D() * 4);
        heading.add(new JLabel(new ImageIcon(logo.getImage().getScaledInstance(
                iconSize, iconSize, Image.SCALE_SMOOTH))), BorderLayout.WEST);
        JPanel title = new JPanel();
        title.setLayout(new BoxLayout(title, BoxLayout.PAGE_AXIS));
        addLine(title, "CoDaPack", font.deriveFont(Font.BOLD, font.getSize2D() * 1.8f));
        addLine(title, "Version " + CoDaPackConf.getDisplayVersion(), font);
        title.add(Box.createVerticalStrut(gap));
        addLine(title, "Compositional data analysis", font);
        heading.add(title, BorderLayout.CENTER);
        heading.setAlignmentX(LEFT_ALIGNMENT);
        information.add(heading);
        information.add(Box.createVerticalStrut(gap * 3));
        information.add(new JSeparator());
        information.add(Box.createVerticalStrut(gap * 2));

        addLine(information, "CoDaStat", font.deriveFont(Font.BOLD, font.getSize2D()));
        addLine(information, "Statistics and Compositional Data Analysis", font);
        addLine(information, "Universitat de Girona", font);
        information.add(Box.createVerticalStrut(gap * 2));
        addLine(information, "Marc Comas-Cufí", font.deriveFont(Font.BOLD, font.getSize2D()));
        addLine(information, "Developer and maintainer", font);
        information.add(Box.createVerticalStrut(gap));

        JTextField email = new JTextField("mcomas@imae.udg.edu");
        email.setEditable(false);
        email.setFont(font);
        email.setBorder(BorderFactory.createEmptyBorder());
        email.setOpaque(false);
        email.setAlignmentX(LEFT_ALIGNMENT);
        email.setMaximumSize(email.getPreferredSize());
        email.getAccessibleContext().setAccessibleName("Contact email");
        information.add(email);
        return information;
    }

    private static void addLine(JPanel panel, String text, Font font) {
        JLabel label = new JLabel(text);
        label.setFont(font);
        label.setAlignmentX(LEFT_ALIGNMENT);
        panel.add(label);
    }
}
