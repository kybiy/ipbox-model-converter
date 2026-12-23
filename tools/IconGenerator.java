import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Gera o ícone do aplicativo (PNGs para a janela e .ico para o executável).
 * Uso (na raiz do projeto): {@code java tools/IconGenerator.java}
 */
public class IconGenerator {

    private static final int[] PNG_SIZES = {16, 24, 32, 48, 64, 128, 256};
    private static final int[] ICO_SIZES = {16, 20, 24, 32, 40, 48, 64, 128, 256};

    public static void main(String[] args) throws IOException {
        Path resources = Path.of("src/main/resources/br/com/ipboxmodelconverter");
        Path packaging = Path.of("packaging/windows");
        Files.createDirectories(resources);
        Files.createDirectories(packaging);

        for (int size : PNG_SIZES) {
            ImageIO.write(draw(size), "png", resources.resolve("app-icon-" + size + ".png").toFile());
        }

        List<byte[]> images = new ArrayList<>();
        for (int size : ICO_SIZES) {
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(draw(size), "png", png);
            images.add(png.toByteArray());
        }
        try (OutputStream out = Files.newOutputStream(packaging.resolve("IPBoxModelConverter.ico"))) {
            writeIco(new DataOutputStream(out), ICO_SIZES, images);
        }
        System.out.println("Ícones gerados em " + resources + " e " + packaging);
    }

    static BufferedImage draw(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.scale(size / 256.0, size / 256.0);

        // Fundo: quadrado arredondado com degradê azul → índigo.
        g.setPaint(new GradientPaint(0, 0, new Color(0x3B82F6), 256, 256, new Color(0x4338CA)));
        g.fill(new RoundRectangle2D.Double(8, 8, 240, 240, 64, 64));

        // Folha (CSV) branca com canto dobrado.
        Path2D sheet = new Path2D.Double();
        sheet.moveTo(62, 44);
        sheet.lineTo(150, 44);
        sheet.lineTo(194, 88);
        sheet.lineTo(194, 212);
        sheet.quadTo(194, 220, 186, 220);
        sheet.lineTo(70, 220);
        sheet.quadTo(62, 220, 62, 212);
        sheet.closePath();
        g.setColor(new Color(255, 255, 255, 245));
        g.fill(sheet);
        Path2D fold = new Path2D.Double();
        fold.moveTo(150, 44);
        fold.lineTo(150, 80);
        fold.quadTo(150, 88, 158, 88);
        fold.lineTo(194, 88);
        fold.closePath();
        g.setColor(new Color(0xBFDBFE));
        g.fill(fold);

        // Grade de tabela.
        g.setColor(new Color(0x2563EB));
        g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new RoundRectangle2D.Double(84, 106, 88, 82, 14, 14));
        g.drawLine(84, 133, 172, 133);
        g.drawLine(84, 160, 150, 160);
        g.drawLine(114, 106, 114, 188);

        // Selo verde com seta (conversão).
        g.setColor(new Color(0x16A34A));
        g.fillOval(150, 150, 84, 84);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(12, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(172, 192, 210, 192);
        Path2D arrow = new Path2D.Double();
        arrow.moveTo(194, 174);
        arrow.lineTo(212, 192);
        arrow.lineTo(194, 210);
        g.draw(arrow);

        g.dispose();
        return img;
    }

    /** Formato ICO com imagens PNG embutidas (suportado pelo Windows Vista e posteriores). */
    static void writeIco(DataOutputStream out, int[] sizes, List<byte[]> images) throws IOException {
        writeShortLE(out, 0);
        writeShortLE(out, 1);
        writeShortLE(out, sizes.length);
        int offset = 6 + 16 * sizes.length;
        for (int i = 0; i < sizes.length; i++) {
            int s = sizes[i];
            out.writeByte(s >= 256 ? 0 : s);
            out.writeByte(s >= 256 ? 0 : s);
            out.writeByte(0);
            out.writeByte(0);
            writeShortLE(out, 1);
            writeShortLE(out, 32);
            writeIntLE(out, images.get(i).length);
            writeIntLE(out, offset);
            offset += images.get(i).length;
        }
        for (byte[] image : images) out.write(image);
        out.flush();
    }

    private static void writeShortLE(DataOutputStream out, int v) throws IOException {
        out.writeByte(v & 0xFF);
        out.writeByte((v >>> 8) & 0xFF);
    }

    private static void writeIntLE(DataOutputStream out, int v) throws IOException {
        writeShortLE(out, v & 0xFFFF);
        writeShortLE(out, (v >>> 16) & 0xFFFF);
    }
}
