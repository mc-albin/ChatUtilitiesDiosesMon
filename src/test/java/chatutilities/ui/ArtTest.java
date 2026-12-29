package chatutilities.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ArtTest {
    private static final Path DIR = Path.of("src/main/resources/assets/chatutilitiesdiosesmon/textures/gui/art");

    /** Every picture the code names exists and is 16x16. */
    @Test
    void picturesExist() throws IOException {
        Pattern use = Pattern.compile("Art\\.of\\(\"([a-z_]+)\"\\)");
        TreeSet<String> names = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher m = use.matcher(Files.readString(p));
                while (m.find()) {
                    names.add(m.group(1));
                }
            }
        }
        for (ConfigScreen.Tab t : ConfigScreen.Tab.values()) {
            names.add(t.icon);
        }
        assertTrue(names.size() > 40, names.toString());
        for (String n : names) {
            BufferedImage img = ImageIO.read(DIR.resolve(n + ".png").toFile());
            assertNotNull(img, n);
            assertEquals(16, img.getWidth(), n);
            assertEquals(16, img.getHeight(), n);
        }
    }

    @Test
    void sameSizeIsUntouchedAndFlatStaysFlat() {
        int[] src = {0xFF112233, 0, 0x80FFFFFF, 0xFF000000};
        assertArrayEquals(src, Art.resize(src, 2, 2));
        int[] flat = new int[256];
        java.util.Arrays.fill(flat, 0xFF336699);
        for (int n : new int[]{7, 12, 24, 28, 42}) {
            for (int p : Art.resize(flat, 16, n)) {
                assertEquals(0xFF336699, p);
            }
        }
    }
}
