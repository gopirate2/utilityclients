import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;

/** Test driver: prints its pid, then renders the HUD so an injected call can fire. */
public final class Run {

    private Run() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("target pid " + ProcessHandle.current().pid());
        Hud hud = new Hud();
        GuiGraphicsExtractor graphics = new GuiGraphicsExtractor();
        for (int i = 0; i < 40; i++) {
            hud.extractRenderState(graphics, "delta");
            Thread.sleep(250);
        }
    }
}
