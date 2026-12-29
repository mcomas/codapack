package coda.util;

import com.itextpdf.awt.PdfGraphics2D;
import com.itextpdf.text.Document;
import com.itextpdf.text.DocumentException;
import com.itextpdf.text.Rectangle;
import com.itextpdf.text.pdf.PdfWriter;

import java.awt.Graphics2D;
import java.awt.geom.Dimension2D;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.function.Consumer;

import org.apache.batik.anim.dom.SAXSVGDocumentFactory;
import org.apache.batik.bridge.BridgeContext;
import org.apache.batik.bridge.DocumentLoader;
import org.apache.batik.bridge.GVTBuilder;
import org.apache.batik.bridge.UserAgentAdapter;
import org.apache.batik.gvt.GraphicsNode;
import org.apache.batik.util.XMLResourceDescriptor;

/**
 * Exports graphics as one-page vector PDF files. Text is written as outlines,
 * so the files do not depend on the fonts installed.
 */
public final class PdfGraphicsExport {
    /** CSS pixels, the unit used by Batik, are 1/96 inch; PDF points are 1/72. */
    private static final double POINTS_PER_PIXEL = 72.0 / 96.0;

    private PdfGraphicsExport() { }

    /** Writes what the painter draws on an area of the given size, in points. */
    public static void write(File target, double width, double height,
            Consumer<Graphics2D> painter) throws IOException {
        // The file is written at the end, so a failure does not leave it damaged.
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Document document = new Document(new Rectangle((float)width, (float)height));
        try {
            PdfWriter writer = PdfWriter.getInstance(document, bytes);
            document.open();
            Graphics2D graphics = new PdfGraphics2D(writer.getDirectContent(),
                    (float)width, (float)height, true);
            try {
                painter.accept(graphics);
            } finally {
                graphics.dispose();
            }
            document.close();
        } catch (DocumentException | RuntimeException ex) {
            throw new IOException("Unable to create the PDF file " + target, ex);
        }
        Files.write(target.toPath(), bytes.toByteArray());
    }

    /** Converts an SVG file, keeping its physical size. */
    public static void writeSvg(File svg, File target) throws IOException {
        SAXSVGDocumentFactory factory = new SAXSVGDocumentFactory(
                XMLResourceDescriptor.getXMLParserClassName());
        org.w3c.dom.Document source = factory.createDocument(svg.toURI().toString());
        UserAgentAdapter userAgent = new UserAgentAdapter();
        BridgeContext context = new BridgeContext(userAgent, new DocumentLoader(userAgent));
        try {
            GraphicsNode node = new GVTBuilder().build(context, source);
            Dimension2D size = context.getDocumentSize();
            write(target, size.getWidth() * POINTS_PER_PIXEL,
                    size.getHeight() * POINTS_PER_PIXEL, graphics -> {
                graphics.scale(POINTS_PER_PIXEL, POINTS_PER_PIXEL);
                node.paint(graphics);
            });
        } catch (RuntimeException ex) {
            throw new IOException("Unable to read the SVG file " + svg, ex);
        } finally {
            context.dispose();
        }
    }
}
