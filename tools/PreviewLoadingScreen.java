import dev.rovia.core.LoadingArt;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Renders the loading screen to a PNG without starting Minecraft. */
public class PreviewLoadingScreen {
    public static void main(String[] args) throws Exception {
        BufferedImage image = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        LoadingArt.draw((x1, y1, x2, y2, argb) -> {
            g.setColor(new Color(argb, true));
            g.fillRect(x1, y1, x2 - x1, y2 - y1);
        }, 1280, 720, 0L, 1f);
        ImageIO.write(image, "png", new File(args[0]));
    }
}
