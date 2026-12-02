package net.kdt.pojavlaunch.customcontrols.buttons;

import net.kdt.pojavlaunch.LwjglGlfwKeycode;

import org.lwjgl.glfw.CallbackBridge;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Opens the chat, types a command like "/sit" and presses Enter. */
public final class ChatCommandSender {
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private ChatCommandSender() {}

    public static void send(String rawCommand) {
        final String command = rawCommand.trim();
        if (command.isEmpty()) return;
        EXECUTOR.execute(() -> {
            try {
                tap(LwjglGlfwKeycode.GLFW_KEY_T);
                // The chat screen opens on the next game tick.
                Thread.sleep(120);
                for (int i = 0; i < command.length(); i++) {
                    CallbackBridge.sendChar(command.charAt(i), 0);
                }
                Thread.sleep(40);
                tap(LwjglGlfwKeycode.GLFW_KEY_ENTER);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private static void tap(int key) throws InterruptedException {
        CallbackBridge.sendKeyPress(key, 0, true);
        Thread.sleep(20);
        CallbackBridge.sendKeyPress(key, 0, false);
    }
}
