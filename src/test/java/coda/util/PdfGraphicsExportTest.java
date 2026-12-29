package coda.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.itextpdf.text.pdf.PdfDictionary;
import com.itextpdf.text.pdf.PdfName;
import com.itextpdf.text.pdf.PdfReader;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfGraphicsExportTest {
    @TempDir
    Path folder;

    private void assertVectorPage(File file, float width, float height) throws IOException {
        // Avoid iText's memory-mapped file reader, which can retain a Windows
        // file lock after close() and prevent @TempDir cleanup.
        PdfReader reader = new PdfReader(Files.readAllBytes(file.toPath()));
        try {
            assertEquals(1, reader.getNumberOfPages());
            assertEquals(width, reader.getPageSize(1).getWidth(), 0.01);
            assertEquals(height, reader.getPageSize(1).getHeight(), 0.01);
            PdfDictionary resources = reader.getPageN(1).getAsDict(PdfName.RESOURCES);
            assertNull(resources.getAsDict(PdfName.XOBJECT), "The page contains an image");
            String content = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
            assertTrue(content.contains(" l\n") || content.contains(" c\n"), "The page has no paths");
        } finally {
            reader.close();
        }
    }

    @Test
    void paintedGraphicsAreVector() throws IOException {
        File target = folder.resolve("painted.pdf").toFile();
        PdfGraphicsExport.write(target, 300, 200, g -> {
            g.setColor(new Color(200, 0, 0, 100));
            g.fillOval(20, 20, 100, 100);
            g.drawString("Sand", 150, 100);
        });
        assertVectorPage(target, 300, 200);
    }

    @Test
    void svgKeepsItsPhysicalSize() throws IOException {
        Path svg = folder.resolve("plot.svg");
        Files.writeString(svg, "<svg xmlns='http://www.w3.org/2000/svg' width='504pt' height='360pt'"
                + " viewBox='0 0 504 360'><path d='M 10 10 L 400 300' stroke='black'/>"
                + "<circle cx='100' cy='100' r='20' fill='red' fill-opacity='0.5'/></svg>");
        File target = folder.resolve("plot.pdf").toFile();
        PdfGraphicsExport.writeSvg(svg.toFile(), target);
        assertVectorPage(target, 504, 360);
    }

    @Test
    void failureDoesNotCreateTheFile() {
        File target = folder.resolve("failed.pdf").toFile();
        assertThrows(IOException.class, () -> PdfGraphicsExport.write(target, 100, 100, g -> {
            throw new IllegalStateException("painting failed");
        }));
        assertFalse(target.exists());
    }
}
