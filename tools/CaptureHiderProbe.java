// Probe for the injector's capture exclusion: real Swing window, real WDA call.
// Run: javac -cp injector/build/libs/injector.jar -d /tmp tools/CaptureHiderProbe.java
//      java -cp "injector/build/libs/injector.jar;/tmp" CaptureHiderProbe
import com.baggute.cheatclient.injector.CaptureHider;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

public final class CaptureHiderProbe {

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JFrame frame = new JFrame("injector probe");
            frame.setUndecorated(true);
            frame.setSize(420, 220);
            frame.setLocation(120, 120);
            frame.setVisible(true);
        });

        CaptureHider.install();
        Thread.sleep(2500L);

        System.out.println("excluded windows = " + CaptureHider.excludedWindows());
        System.out.println("state            = " + CaptureHider.lastError());
        System.exit(0);
    }
}
