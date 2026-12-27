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

package coda.gui.menu;

import coda.CoDaStats;
import coda.DataFrame;
import coda.ext.jama.Matrix;
import coda.gui.CoDaPackConf;
import coda.gui.CoDaPackMain;
import coda.gui.output.OutputPlotHeader;
import coda.gui.utils.DataSelector1to1;
import coda.plot2.PlotUtils;
import coda.plot2.TernaryPlot2dDisplay;
import coda.plot2.TernaryPlot3dDisplay;
import coda.plot2.objects.Ternary2dCurveObject;
import coda.plot2.objects.Ternary2dDataObject;
import coda.plot2.objects.Ternary2dGridObject;
import coda.plot2.objects.Ternary2dObject;
import coda.plot2.objects.Ternary3dDataObject;
import coda.plot2.objects.Ternary3dObject;
import coda.plot2.objects.Ternary3dSurfaceObject;
import coda.plot2.window.TernaryPlot2dWindow;
import java.awt.Color;
import java.util.ArrayList;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTextField;

/**
 *
 * @author mcomas
 */
public class CenterConfidenceRegionPlotMenu extends AbstractMenuDialog{
    
    public static final long serialVersionUID = 1L;
    private static final String yamlUrl = "Graphs.Center Confidence Region.yaml";
    private static final String helpTitle = "Ternary Center Confidence Region Help Menu";
    
    JTextField predLevel;
    JLabel text1 = new JLabel("Confidence level");
    DataFrame df;
    ArrayList<String> names;
    
    public CenterConfidenceRegionPlotMenu(final CoDaPackMain mainApp){
        super(mainApp, "Ternary Center Confidence Region Menu", new DataSelector1to1(mainApp.getActiveDataFrame(), true));//, false, true, false);
        super.setHelpMenuConfiguration(yamlUrl, helpTitle);
        
        predLevel =  new JTextField("0.90 0.95 0.99", 14);

        optionsPanel.add(text1);
        optionsPanel.add(predLevel);
        this.names = new ArrayList<String>(mainApplication.getActiveDataFrame().getNames());
    }
    @Override
    public void acceptButtonActionPerformed() {

        String selectedNames[] = ds.getSelectedData();

        String[] v = predLevel.getText().split(" ");

        double [] confidence = new double[v.length];

        for(int i=0;i<v.length;i++) confidence[i] = Double.parseDouble(v[i]);

        if(selectedNames.length == 3){// || selectedNames.length == 4){
            df = mainApplication.getActiveDataFrame();
            boolean[] selection = getValidComposition(df, selectedNames);
            int [] mapping = df.getMapingToData(selectedNames, selection);
            double[][] data = df.getNumericalData(selectedNames, mapping);         

            String groupedBy = ds.getSelectedGroup();
            int[] groups = null;
            String[] categories = null;


            CoDaPackMain.outputPanel.addOutput(
                    new OutputPlotHeader("Ternary Center Confidence Region", selectedNames));

            if(groupedBy != null){
                /*
                 * Obtaining the groups and the categories for non lost data
                 */
                groups  = coda.Utils.reduceData(df.getDefinedGroup(groupedBy), selection);
                categories =  coda.Utils.getCategories(df.getCategoricalData(groupedBy), selection);

            }            
            if(selectedNames.length == 3){

                TernaryPlot2dDisplay display = new TernaryPlot2dDisplay(selectedNames);

                double definedGrid[] = {0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9};
                Ternary2dObject gridObject = new Ternary2dGridObject(display, definedGrid);
                display.addCoDaObject(gridObject);

                double xdata[][] = null;

                int limit = categories == null ? 1 : categories.length;
                for(int gr=0;gr<limit;gr++){

                    if(categories == null) xdata = data;
                    else xdata = coda.Utils.reduceData(data, groups, gr);

                    double transData[][] = new Matrix(xdata).transpose().getArray();
                    Ternary2dDataObject dataObject = new Ternary2dDataObject(display, transData);
                    dataObject.setName(categories == null
                            ? df.getName() + ": " + String.join(", ", selectedNames) : categories[gr]);
                    Color groupColor = new coda.plot.CoDaDisplayConfiguration().getColor("data",gr);
                    dataObject.setColor(groupColor);
                    display.addCoDaObject(dataObject);

                    Color[] shades = PlotUtils.levelColors(categories == null ? Color.red : groupColor, confidence);
                    for(int i=0;i<confidence.length;i++){
                        Ternary2dCurveObject curveObject = new Ternary2dCurveObject(display,
                                PlotUtils.confidenceRegion2d(xdata, confidence[i]));
                        curveObject.setName("Confidence region " + confidence[i]
                                + (categories == null ? "" : " (" + categories[gr] + ")"));
                        curveObject.setColor(shades[i]);
                        display.addCoDaObject(curveObject);
                    }
                }
                TernaryPlot2dWindow plot = new TernaryPlot2dWindow(df, display, "Ternary Center Confidence Region", this.yamlFile, this.helpTitle);
                plot.setCenter(CoDaStats.center(data));
                plot.setTableSource(mainApplication::getAllDataFrames, mainApplication::getActiveDataFrame);
                plot.setLocationRelativeTo(mainApplication);
                plot.setVisible(true);
            }else{// selectedNames.length == 4
                TernaryPlot3dDisplay display = new TernaryPlot3dDisplay(selectedNames);


                double transData[][] = new Matrix(data).transpose().getArray();
                Ternary3dObject dataObject = new Ternary3dDataObject(display, transData);
                dataObject.setColor(new Color(70, 70, 200));
                display.addCoDaObject(dataObject);

                for(int i=0;i<confidence.length;i++){
                    Ternary3dObject ellipsoid3 = new Ternary3dSurfaceObject(display,
                            PlotUtils.predictiveRegion3d(transData, confidence[i]));
                    ellipsoid3.setColor(new Color(230, 200, 200));
                    display.addCoDaObject(ellipsoid3);
                    /*
                    Ternary3dObject curveObject = new Ternary2dCurveObject(display,
                            PlotUtils.predictiveRegion2d(data, confidence[i]));
                    curveObject.setColor(Color.black);
                    display.addCoDaObject(curveObject);
                     * */
                }


                /*
                TernaryPlot3dBuilder builder = new TernaryPlot3dBuilder(selectedNames, data);
                builder.mapping(mapping);

                if(groupedBy != null){
                    builder.groups(coda.Utils.reduceData(
                            df.getDefinedGroup(groupedBy),
                            selection), coda.Utils.getCategories(
                            df.getCategoricalData(groupedBy),selection));
                }
                TernaryPlot3dDisplay display = builder.build();
                plot = new TernaryPlot3dWindow(display, "Ternary Center Confidence Region 3d");
                plot.setLocationRelativeTo(mainApplication);
                 * */

            }
            
            setVisible(false);
        }else{
            JOptionPane.showMessageDialog(this, "<html>Select <b>three</b> variables</html>");
        }
        
    }
    
    public DataFrame getDataFrame(){
        return this.df;
    }
    
    public ArrayList<String> getDataFrameNames(){
        return this.names;
    }
}
