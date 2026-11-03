package com.gym;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

import java.nio.file.Files;
import java.nio.file.Path;

@SpringBootApplication
public class GymManagementApplication {
    public static void main(String[] args) {
        if (System.getProperty("app.dev.db.path") == null) {
            Path cwd = Path.of("").toAbsolutePath().normalize();
            Path backendDir = Files.isDirectory(cwd.resolve("backend")) ? cwd.resolve("backend") : cwd;
            Path dbPath = backendDir.resolve("data").resolve("gymdb").toAbsolutePath().normalize();
            System.setProperty("app.dev.db.path", dbPath.toString().replace('\\', '/'));
        }
        ConfigurableApplicationContext ctx = SpringApplication.run(GymManagementApplication.class, args);
        for (String arg : args) {
            if ("--exit-after-init".equals(arg)) {
                SpringApplication.exit(ctx, () -> 0);
                return;
            }
        }
    }
}
