import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import javax.imageio.ImageIO;

/**
 * Zero-dependency JDK 17 vector renderer for CalmaPhone brand assets.
 *
 * Geometry mirrors artwork/svg/calma_background.svg, calma_logo_front.svg, and
 * calma_icon_combined.svg in the 108x108 Android Adaptive Icon coordinate space.
 *
 * Usage:
 *     java artwork/RenderAssets.java
 */
public class RenderAssets {

    private static final Color BG_NAVY = new Color(0x11, 0x2D, 0x44);
    private static final Color BG_TEAL = new Color(0x14, 0x59, 0x6B);
    private static final Color BG_EMERALD = new Color(0x18, 0x8B, 0x6B);

    private static final Color ARC_SKY = new Color(0x38, 0xBD, 0xF8);
    private static final Color ARC_MINT = new Color(0x34, 0xD3, 0x99);

    // Optical center and scale for the inner telephone handset inside the (54, 54) C-arc.
    // Slightly offset up-right because the L-shaped receiver's visual mass sits bottom-left.
    private static final double HANDSET_CX = 55.2;
    private static final double HANDSET_CY = 53.6;
    private static final double HANDSET_SCALE = 1.50;

    public static void main(String[] args) throws IOException {
        Path projectRoot = resolveProjectRoot();
        Path artworkDir = projectRoot.resolve("artwork");
        Path resDir = projectRoot.resolve("app/src/main/res");
        Path drawableNodpi = resDir.resolve("drawable-nodpi");
        Path websiteIcon = projectRoot.resolve("website/assets/icon-512.png");

        Files.createDirectories(drawableNodpi);

        System.out.println("============================================================");
        System.out.println("CalmaPhone Asset Renderer (Java2D)");
        System.out.println("============================================================");

        // 1. Android Adaptive Icon Layers (432x432)
        writePng(renderIcon(432, true, false, false), drawableNodpi.resolve("ic_launcher_background.png"));
        writePng(renderIcon(432, false, true, true), drawableNodpi.resolve("ic_launcher_foreground.png"));
        System.out.println(" -> drawable-nodpi/ic_launcher_background.png & ic_launcher_foreground.png (432x432)");

        // 2. Combined Master Branding Icons (opaque RGB, no alpha for Google Play)
        BufferedImage master1024 = renderIcon(1024, true, true, false);
        BufferedImage master512 = renderIcon(512, true, true, false);
        Path icon512 = artworkDir.resolve("calma_icon_512.png");
        Path icon1024 = artworkDir.resolve("calma_icon_1024.png");
        writePng(master512, icon512);
        writePng(master1024, icon1024);
        System.out.println(" -> artwork/calma_icon_512.png & calma_icon_1024.png (opaque RGB)");

        // 3. Static Website & Caregiver PWA Icon
        if (Files.isDirectory(websiteIcon.getParent())) {
            Files.copy(icon512, websiteIcon, StandardCopyOption.REPLACE_EXISTING);
            System.out.println(" -> website/assets/icon-512.png updated");
        }

        // 4. Legacy Mipmaps (Square + Round)
        String[] folders = {"mipmap-mdpi", "mipmap-hdpi", "mipmap-xhdpi", "mipmap-xxhdpi", "mipmap-xxxhdpi"};
        int[] sizes = {48, 72, 96, 144, 192};

        BufferedImage roundMaster = applyCircularMask(master1024);
        for (int i = 0; i < folders.length; i++) {
            Path folderPath = resDir.resolve(folders[i]);
            Files.createDirectories(folderPath);
            int size = sizes[i];

            // Render directly at 4x supersample and downsample for razor-sharp legacy mipmaps.
            BufferedImage sq = downsample(renderIcon(size * 4, true, true, false), size, false);
            BufferedImage rd = downsample(applyCircularMask(renderIcon(size * 4, true, true, false)), size, true);
            writePng(sq, folderPath.resolve("ic_launcher.png"));
            writePng(rd, folderPath.resolve("ic_launcher_round.png"));
            System.out.printf(" -> %s: ic_launcher.png & ic_launcher_round.png (%dx%d)%n", folders[i], size, size);
        }

        // 5. Intro Screen Logo (1024x1024 transparent, tightly cropped to foreground bbox + 4% padding)
        BufferedImage fg2048 = renderIcon(2048, false, true, true);
        BufferedImage introLogo = cropAndResizeSquare(fg2048, 1024, 0.04);
        writePng(introLogo, drawableNodpi.resolve("ic_calma_intro_logo.png"));
        System.out.println(" -> drawable-nodpi/ic_calma_intro_logo.png (1024x1024 cropped)");

        System.out.println("============================================================");
        System.out.println("Asset rendering completed successfully!");
        System.out.println("============================================================");
    }

    private static Path resolveProjectRoot() {
        Path cwd = Paths.get("").toAbsolutePath();
        if (Files.isDirectory(cwd.resolve("artwork")) && Files.isDirectory(cwd.resolve("app"))) {
            return cwd;
        }
        if (cwd.getFileName() != null && cwd.getFileName().toString().equals("artwork")) {
            return cwd.getParent();
        }
        throw new IllegalStateException("Run from the repository root or artwork/ directory");
    }

    private static BufferedImage renderIcon(int size, boolean drawBg, boolean drawFg, boolean withAlpha) {
        int type = withAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage image = new BufferedImage(size, size, type);
        Graphics2D g = image.createGraphics();
        applyQualityHints(g);

        double scale = size / 108.0;
        g.scale(scale, scale);

        if (drawBg) {
            LinearGradientPaint bgPaint = new LinearGradientPaint(
                    new Point2D.Double(0.0, 0.0),
                    new Point2D.Double(108.0, 108.0),
                    new float[]{0.0f, 0.5f, 1.0f},
                    new Color[]{BG_NAVY, BG_TEAL, BG_EMERALD}
            );
            g.setPaint(bgPaint);
            g.fillRect(0, 0, 108, 108);
        }

        if (drawFg) {
            drawForeground(g);
        }

        g.dispose();
        return image;
    }

    private static void drawForeground(Graphics2D g) {
        // 1. Open Circular "C" Arc centered at (54, 54), radius 25, stroke 6.2.
        // SVG path: M 69.05 73.96 A 25 25 0 1 1 69.05 34.04
        // In Java2D Arc2D: 0 deg = 3 o'clock, positive angles go counter-clockwise.
        // Top endpoint (69.05, 34.04) is at +53 deg; sweeping +254 deg CCW reaches -53 deg (69.05, 73.96).
        LinearGradientPaint arcPaint = new LinearGradientPaint(
                new Point2D.Double(54.0, 29.0),
                new Point2D.Double(54.0, 79.0),
                new float[]{0.0f, 1.0f},
                new Color[]{ARC_SKY, ARC_MINT}
        );
        g.setPaint(arcPaint);
        g.setStroke(new BasicStroke(6.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Arc2D.Double cArc = new Arc2D.Double(54.0 - 25.0, 54.0 - 25.0, 50.0, 50.0, 53.0, 254.0, Arc2D.OPEN);
        g.draw(cArc);

        // 2. Three Orbital Dots on the right aperture (calm voice / connection motif).
        g.setPaint(ARC_MINT);
        g.fill(new Ellipse2D.Double(77.5 - 3.5, 41.8 - 3.5, 7.0, 7.0));

        g.setPaint(ARC_SKY);
        g.fill(new Ellipse2D.Double(81.5 - 3.5, 54.0 - 3.5, 7.0, 7.0));

        g.setPaint(ARC_MINT);
        g.fill(new Ellipse2D.Double(77.5 - 3.5, 66.2 - 3.5, 7.0, 7.0));

        // 3. Minimalist Geometric Telephone Handset (diagonally symmetric around optical center).
        g.setPaint(Color.WHITE);
        g.fill(buildHandsetPath(HANDSET_CX, HANDSET_CY, HANDSET_SCALE));
    }

    private static Path2D.Double buildHandsetPath(double cx, double cy, double s) {
        // Canonical 24x24 architectural rounded telephone handset, strictly mirror-symmetric
        // across the diagonal x + y = 24, mapped via (px, py) -> (cx + (px-12)*s, cy + (py-12)*s).
        Path2D.Double p = new Path2D.Double();

        // Start at top-left outer side just below the earpiece corner: (3.0, 5.2)
        p.moveTo(tx(cx, s, 3.0), ty(cy, s, 5.2));

        // 1. Crisp architectural top-left corner of earpiece -> top edge (5.0, 3.0)
        p.curveTo(tx(cx, s, 3.0), ty(cy, s, 3.85), tx(cx, s, 3.85), ty(cy, s, 3.0), tx(cx, s, 5.15), ty(cy, s, 3.0));

        // 2. Top edge of earpiece -> rounded top-right corner (8.9, 4.4)
        p.lineTo(tx(cx, s, 7.15), ty(cy, s, 3.0));
        p.curveTo(tx(cx, s, 8.20), ty(cy, s, 3.0), tx(cx, s, 9.00), ty(cy, s, 3.70), tx(cx, s, 9.20), ty(cy, s, 4.75));

        // 3. Slightly tapered right face of earpiece -> crisp rounded inner corner (9.4, 8.5)
        p.lineTo(tx(cx, s, 9.65), ty(cy, s, 7.25));
        p.curveTo(tx(cx, s, 9.82), ty(cy, s, 8.15), tx(cx, s, 9.50), ty(cy, s, 8.95), tx(cx, s, 8.80), ty(cy, s, 9.55));

        // 4. Sculpted step inward to the ergonomic waist neck (7.65, 10.6)
        p.lineTo(tx(cx, s, 7.75), ty(cy, s, 10.45));
        p.curveTo(tx(cx, s, 7.35), ty(cy, s, 10.80), tx(cx, s, 7.30), ty(cy, s, 11.35), tx(cx, s, 7.60), ty(cy, s, 11.85));

        // 5. Smooth concave inner grip from earpiece neck -> 45-deg midpoint (10.2, 13.8) -> mouthpiece neck
        // Symmetry check: R(7.60, 11.85) = (12.15, 16.40)
        p.curveTo(tx(cx, s, 8.45), ty(cy, s, 13.25), tx(cx, s, 10.75), ty(cy, s, 15.55), tx(cx, s, 12.15), ty(cy, s, 16.40));

        // 6. Mouthpiece neck -> sculpted step outward (exact mirror of #4)
        p.curveTo(tx(cx, s, 12.65), ty(cy, s, 16.70), tx(cx, s, 13.20), ty(cy, s, 16.65), tx(cx, s, 13.55), ty(cy, s, 16.25));
        p.lineTo(tx(cx, s, 14.45), ty(cy, s, 15.20));

        // 7. Mouthpiece inner corner -> slightly tapered top face (exact mirror of #3)
        p.curveTo(tx(cx, s, 15.05), ty(cy, s, 14.50), tx(cx, s, 15.85), ty(cy, s, 14.18), tx(cx, s, 16.75), ty(cy, s, 14.35));
        p.lineTo(tx(cx, s, 19.25), ty(cy, s, 14.80));

        // 8. Mouthpiece outer-right corner -> right edge (exact mirror of #2)
        p.curveTo(tx(cx, s, 20.30), ty(cy, s, 15.00), tx(cx, s, 21.00), ty(cy, s, 15.80), tx(cx, s, 21.00), ty(cy, s, 16.85));
        p.lineTo(tx(cx, s, 21.00), ty(cy, s, 18.85));

        // 9. Crisp architectural bottom-right corner -> bottom edge (18.8, 21.0) (exact mirror of #1)
        p.curveTo(tx(cx, s, 21.00), ty(cy, s, 20.15), tx(cx, s, 20.15), ty(cy, s, 21.00), tx(cx, s, 18.80), ty(cy, s, 21.00));

        // 10. Grand continuous curved outer spine: (18.8, 21.0) -> (7.35, 16.65) -> (3.0, 5.2)
        // Two symmetric cubics joined with C1 continuity along 45 deg at outer midpoint (7.35, 16.65)
        p.curveTo(tx(cx, s, 13.60), ty(cy, s, 21.00), tx(cx, s, 9.65), ty(cy, s, 18.95), tx(cx, s, 7.35), ty(cy, s, 16.65));
        p.curveTo(tx(cx, s, 5.05), ty(cy, s, 14.35), tx(cx, s, 3.00), ty(cy, s, 10.40), tx(cx, s, 3.00), ty(cy, s, 5.20));

        p.closePath();
        return p;
    }

    private static double tx(double cx, double s, double px) {
        return cx + (px - 12.0) * s;
    }

    private static double ty(double cy, double s, double py) {
        return cy + (py - 12.0) * s;
    }

    private static BufferedImage applyCircularMask(BufferedImage source) {
        int size = source.getWidth();
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        applyQualityHints(g);

        // Matches generate_assets.py ellipse (38..986 in 1024px space -> 3.71% inset).
        double inset = size * (38.0 / 1024.0);
        double diameter = size - 2.0 * inset;
        g.setClip(new Ellipse2D.Double(inset, inset, diameter, diameter));
        g.drawImage(source, 0, 0, null);
        g.dispose();
        return out;
    }

    private static BufferedImage downsample(BufferedImage src, int targetSize, boolean withAlpha) {
        int type = withAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        // Progressive halving for crisp, artifact-free downscaling.
        BufferedImage current = src;
        while (current.getWidth() / 2 >= targetSize) {
            int nextSize = current.getWidth() / 2;
            BufferedImage step = new BufferedImage(nextSize, nextSize, type);
            Graphics2D g = step.createGraphics();
            applyQualityHints(g);
            g.drawImage(current, 0, 0, nextSize, nextSize, null);
            g.dispose();
            current = step;
        }
        if (current.getWidth() == targetSize) {
            return current;
        }
        BufferedImage out = new BufferedImage(targetSize, targetSize, type);
        Graphics2D g = out.createGraphics();
        applyQualityHints(g);
        g.drawImage(current, 0, 0, targetSize, targetSize, null);
        g.dispose();
        return out;
    }

    private static BufferedImage cropAndResizeSquare(BufferedImage src, int targetSize, double padRatio) {
        int w = src.getWidth();
        int h = src.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int alpha = (src.getRGB(x, y) >>> 24) & 0xFF;
                if (alpha > 0) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        int side = Math.max(maxX - minX + 1, maxY - minY + 1);
        int cx = (minX + maxX + 1) / 2;
        int cy = (minY + maxY + 1) / 2;
        int pad = (int) Math.round(side * padRatio);
        int cropSide = side + 2 * pad;
        int x0 = cx - cropSide / 2;
        int y0 = cy - cropSide / 2;

        BufferedImage cropped = new BufferedImage(cropSide, cropSide, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = cropped.createGraphics();
        applyQualityHints(g);
        g.drawImage(src, -x0, -y0, null);
        g.dispose();

        return downsample(cropped, targetSize, true);
    }

    private static void applyQualityHints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    }

    private static void writePng(BufferedImage img, Path dest) throws IOException {
        Files.createDirectories(dest.getParent());
        ImageIO.write(img, "PNG", dest.toFile());
    }
}
