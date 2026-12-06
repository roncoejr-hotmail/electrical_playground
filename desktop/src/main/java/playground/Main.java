package playground;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import playground.app.App;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws Exception {
        // macOS requires GLFW on the process's first thread; relaunch with the flag if we weren't started that way.
        boolean mac = System.getProperty("os.name", "").toLowerCase().contains("mac");
        if (mac && !"1".equals(System.getenv("JAVA_STARTED_ON_FIRST_THREAD_" + ProcessHandle.current().pid()))) {
            List<String> cmd = new ArrayList<>();
            cmd.add(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java");
            cmd.add("-XstartOnFirstThread");
            cmd.addAll(ManagementFactory.getRuntimeMXBean().getInputArguments());
            cmd.add("-cp");
            cmd.add(System.getProperty("java.class.path"));
            cmd.add(Main.class.getName());
            cmd.addAll(List.of(args));
            System.exit(new ProcessBuilder(cmd).inheritIO().start().waitFor());
        }
        String lesson = null;
        for (int i = 0; i + 1 < args.length; i++) if (args[i].equals("--lesson")) lesson = args[i + 1];
        new App(lesson).run();
    }
}
