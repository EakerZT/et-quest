package xyz.eaker.etquesteditor.bridge;

import net.minecraft.server.MinecraftServer;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Thread-safe bridge marshalling background HTTP thread requests onto the Minecraft server thread.
 */
public final class MainThreadBridge {
    private static final long TIMEOUT_SECONDS = 5L;

    private volatile MinecraftServer server;

    public void attachServer(MinecraftServer server) {
        this.server = server;
    }

    public void detachServer() {
        this.server = null;
    }

    public MinecraftServer server() {
        return server;
    }

    public <T> T callOnMainThread(Supplier<T> supplier) {
        MinecraftServer srv = this.server;
        if (srv == null || srv.isSameThread()) {
            return supplier.get();
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        srv.execute(() -> {
            try {
                future.complete(supplier.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            return future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("Main thread execution failed or timed out: " + e.getMessage(), e);
        }
    }

    public void runOnMainThread(Runnable runnable) {
        callOnMainThread(() -> {
            runnable.run();
            return null;
        });
    }
}
