/**
 * Dummy attach target for verifying the injector without Minecraft:
 *
 *   javac -d injector/test/out injector/test/Target.java
 *   java -cp injector/test/out Target &
 *   java -jar injector/build/libs/injector.jar --inject <pid> --hook Target#spin --wait 5
 *
 * Expected: "instrumented Target#spin", then an "-> Target#spin" line per loop.
 */
public final class Target {

    public static void main(String[] args) throws Exception {
        long deadline = System.currentTimeMillis() + 120_000L;
        System.out.println("target pid " + ProcessHandle.current().pid());
        while (System.currentTimeMillis() < deadline) {
            spin();
            Thread.sleep(400);
        }
    }

    static int spin() {
        return 42;
    }
}
