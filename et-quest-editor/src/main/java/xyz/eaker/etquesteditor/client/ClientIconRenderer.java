package xyz.eaker.etquesteditor.client;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import xyz.eaker.etquesteditor.ETQuestEditorMod;
import xyz.eaker.etquesteditor.bridge.IconAssetService;
import xyz.eaker.etquesteditor.bridge.PngEncoder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Client-side offscreen icon renderer for Minecraft 26.1.2.
 * <ul>
 *     <li><b>Items</b>: Renders a 4x4 batch of 64x64 icons per frame into a reusable offscreen {@link GpuTexture}
 *     following vanilla {@code GuiItemAtlas#drawToSlot}, then asynchronously copies pixels back via
 *     {@link CommandEncoder#copyTextureToBuffer} and encodes straight-alpha PNGs off the render thread.</li>
 *     <li><b>Fluids</b>: Extracts frame 0 directly from the active 26.1.2 {@link FluidModel}'s still sprite
 *     ({@link SpriteContents#getOriginalImage()}) and applies {@code fluidTintSource().colorAsStack(...)},
 *     falling back to the fluid's bucket item when necessary.</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class ClientIconRenderer implements IconAssetService.ClientRenderer, AutoCloseable {
    private static final int SLOT_SIZE = 64;
    private static final int GRID_DIM = 4;
    private static final int MAX_BATCH = GRID_DIM * GRID_DIM; // 16 icons per GPU batch
    private static final int ATLAS_SIZE = SLOT_SIZE * GRID_DIM; // 256x256
    private static final int FULL_BRIGHT_LIGHT = 15728880; // Packed block=15, sky=15 (0x00F000F0)

    private record ItemJob(ItemStack stack, CompletableFuture<byte[]> future) {
    }

    private record FluidJob(FluidStack fluid, CompletableFuture<byte[]> future) {
    }

    private final ConcurrentLinkedQueue<ItemJob> itemQueue = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<FluidJob> fluidQueue = new ConcurrentLinkedQueue<>();
    private final ExecutorService pngEncoderPool = Executors.newVirtualThreadPerTaskExecutor();

    private final PoseStack poseStack = new PoseStack();
    private final Projection projection = new Projection();
    private final ItemStackRenderState scratchItemState = new ItemStackRenderState();

    private GpuTexture colorTexture;
    private GpuTextureView colorTextureView;
    private GpuTexture depthTexture;
    private GpuTextureView depthTextureView;
    private ProjectionMatrixBuffer projectionMatrixBuffer;
    private boolean readbackInFlight = false;

    @Override
    public CompletableFuture<byte[]> renderItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<byte[]> future = new CompletableFuture<>();
        itemQueue.add(new ItemJob(stack.copy(), future));
        return future;
    }

    @Override
    public CompletableFuture<byte[]> renderFluid(FluidStack fluid) {
        if (fluid == null || fluid.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<byte[]> future = new CompletableFuture<>();
        fluidQueue.add(new FluidJob(fluid.copy(), future));
        return future;
    }

    /**
     * Executed on the client render thread right after {@code GameRenderer#render}.
     */
    public void onRenderFramePost(RenderFrameEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null || mc.getModelManager() == null) {
            return;
        }

        // 1. Drain fluid jobs (pure CPU sprite extraction + tint, very fast)
        drainFluidJobs(mc);

        // 2. Render up to MAX_BATCH item jobs into our offscreen GPU atlas if no readback is active
        if (!readbackInFlight && !itemQueue.isEmpty()) {
            processItemBatch(mc);
        }
    }

    private void drainFluidJobs(Minecraft mc) {
        int processed = 0;
        FluidJob job;
        while (processed < 16 && (job = fluidQueue.poll()) != null) {
            if (job.future.isDone()) {
                continue;
            }
            processed++;
            try {
                byte[] png = extractFluidPng(mc, job.fluid);
                if (png != null) {
                    job.future.complete(png);
                } else {
                    // Fallback: render the fluid's bucket item via the GPU item pipeline
                    Item bucket = job.fluid.getFluid().getBucket();
                    if (bucket != Items.AIR && bucket != Items.BUCKET) {
                        itemQueue.add(new ItemJob(new ItemStack(bucket), job.future));
                    } else {
                        job.future.complete(null);
                    }
                }
            } catch (Throwable t) {
                ETQuestEditorMod.LOGGER.debug("Failed to extract fluid icon for {}", job.fluid.getFluid(), t);
                job.future.complete(null);
            }
        }
    }

    private byte[] extractFluidPng(Minecraft mc, FluidStack fluidStack) throws IOException {
        FluidModel model = mc.getModelManager()
                .getFluidStateModelSet()
                .get(fluidStack.getFluid().defaultFluidState());
        if (model == null || model.stillMaterial() == null) {
            return null;
        }

        int tint = model.fluidTintSource() != null
                ? model.fluidTintSource().colorAsStack(fluidStack)
                : 0xFFFFFFFF;
        if ((tint & 0xFF000000) == 0) {
            tint |= 0xFF000000;
        }

        TextureAtlasSprite sprite = model.stillMaterial().sprite();
        if (sprite != null) {
            SpriteContents contents = sprite.contents();
            NativeImage original = contents.getOriginalImage();
            if (original != null) {
                int frameW = Math.min(contents.width(), original.getWidth());
                int frameH = Math.min(contents.height(), original.getHeight());
                if (frameW > 0 && frameH > 0) {
                    return encodeTintedFrame(original, frameW, frameH, tint);
                }
            }
            // Fallback: read the raw sprite PNG from ResourceManager and crop frame 0
            byte[] fromResource = loadSpriteFrameFromResource(mc.getResourceManager(), contents.name(), tint);
            if (fromResource != null) {
                return fromResource;
            }
        }
        return null;
    }

    private byte[] loadSpriteFrameFromResource(ResourceManager rm, Identifier spriteName, int tint) {
        Identifier texId = Identifier.fromNamespaceAndPath(
                spriteName.getNamespace(),
                "textures/" + spriteName.getPath() + ".png"
        );
        Optional<Resource> res = rm.getResource(texId);
        if (res.isEmpty()) {
            return null;
        }
        try (InputStream is = res.get().open(); NativeImage img = NativeImage.read(is)) {
            int w = img.getWidth();
            int h = img.getHeight();
            if (w <= 0 || h <= 0) {
                return null;
            }
            // Animated vertical strips have h = N * w; take frame 0 (top square)
            int frameH = (h > w && h % w == 0) ? w : Math.min(w, h);
            return encodeTintedFrame(img, w, frameH, tint);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private byte[] encodeTintedFrame(NativeImage src, int frameW, int frameH, int tint) throws IOException {
        int[] pixels = new int[frameW * frameH];
        for (int y = 0; y < frameH; y++) {
            int row = y * frameW;
            for (int x = 0; x < frameW; x++) {
                int argb = src.getPixel(x, y);
                pixels[row + x] = tint == 0xFFFFFFFF ? argb : PngEncoder.multiplyTint(argb, tint);
            }
        }
        int targetSize = Math.max(SLOT_SIZE, Math.max(frameW, frameH));
        int[] scaled = PngEncoder.nearestScale(pixels, frameW, frameH, targetSize, targetSize);
        return PngEncoder.encodeArgb(targetSize, targetSize, scaled);
    }

    private void processItemBatch(Minecraft mc) {
        List<ItemJob> batch = new ArrayList<>(MAX_BATCH);
        ItemJob job;
        while (batch.size() < MAX_BATCH && (job = itemQueue.poll()) != null) {
            if (!job.future.isDone()) {
                batch.add(job);
            }
        }
        if (batch.isEmpty()) {
            return;
        }

        ensureGpuResources();

        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        encoder.clearColorAndDepthTextures(colorTexture, 0, depthTexture, 1.0);

        SubmitNodeStorage submitNodeStorage = mc.gameRenderer.getSubmitNodeStorage();
        FeatureRenderDispatcher featureRenderDispatcher = mc.gameRenderer.getFeatureRenderDispatcher();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();

        List<ItemJob> renderedJobs = new ArrayList<>(batch.size());

        GpuTextureView prevColorOverride = RenderSystem.outputColorTextureOverride;
        GpuTextureView prevDepthOverride = RenderSystem.outputDepthTextureOverride;
        RenderSystem.backupProjectionMatrix();

        try {
            projection.setupOrtho(-1000.0F, 1000.0F, ATLAS_SIZE, ATLAS_SIZE, true);

            for (ItemJob itemJob : batch) {
                scratchItemState.clear();
                try {
                    mc.getItemModelResolver().updateForTopItem(
                            scratchItemState,
                            itemJob.stack,
                            ItemDisplayContext.GUI,
                            mc.level,
                            null,
                            0
                    );
                } catch (Throwable t) {
                    ETQuestEditorMod.LOGGER.debug("Model resolve failed for {}", itemJob.stack.getItem(), t);
                    itemJob.future.complete(null);
                    continue;
                }

                if (scratchItemState.isEmpty()) {
                    itemJob.future.complete(null);
                    continue;
                }

                int slotIdx = renderedJobs.size();
                renderedJobs.add(itemJob);

                int col = slotIdx % GRID_DIM;
                int row = slotIdx / GRID_DIM;
                int left = col * SLOT_SIZE;
                int top = row * SLOT_SIZE;
                int bottom = top + SLOT_SIZE;

                poseStack.pushPose();
                poseStack.translate(left + SLOT_SIZE / 2.0F, top + SLOT_SIZE / 2.0F, 0.0F);
                poseStack.scale(SLOT_SIZE, -SLOT_SIZE, SLOT_SIZE);

                RenderSystem.outputColorTextureOverride = colorTextureView;
                RenderSystem.outputDepthTextureOverride = depthTextureView;
                RenderSystem.setProjectionMatrix(projectionMatrixBuffer.getBuffer(projection), ProjectionType.ORTHOGRAPHIC);
                RenderSystem.enableScissorForRenderTypeDraws(left, ATLAS_SIZE - bottom, SLOT_SIZE, SLOT_SIZE);

                Lighting.Entry lighting = scratchItemState.usesBlockLight()
                        ? Lighting.Entry.ITEMS_3D
                        : Lighting.Entry.ITEMS_FLAT;
                mc.gameRenderer.getLighting().setupFor(lighting);

                try {
                    scratchItemState.submit(
                            poseStack,
                            submitNodeStorage,
                            FULL_BRIGHT_LIGHT,
                            OverlayTexture.NO_OVERLAY,
                            0
                    );
                    featureRenderDispatcher.renderAllFeatures();
                    bufferSource.endBatch();
                } catch (Throwable t) {
                    ETQuestEditorMod.LOGGER.debug("Offscreen render failed for {}", itemJob.stack.getItem(), t);
                } finally {
                    RenderSystem.disableScissorForRenderTypeDraws();
                    poseStack.popPose();
                    submitNodeStorage.endFrame();
                    featureRenderDispatcher.endFrame();
                }
            }
        } finally {
            RenderSystem.outputColorTextureOverride = prevColorOverride;
            RenderSystem.outputDepthTextureOverride = prevDepthOverride;
            RenderSystem.restoreProjectionMatrix();
            mc.gameRenderer.getLighting().setupFor(Lighting.Entry.ITEMS_3D);
        }

        if (renderedJobs.isEmpty()) {
            return;
        }

        int pixelSize = colorTexture.getFormat().pixelSize();
        long byteSize = (long) ATLAS_SIZE * ATLAS_SIZE * pixelSize;
        GpuBuffer readbackBuffer = device.createBuffer(
                () -> "ETQuest icon readback",
                GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST,
                byteSize
        );
        readbackInFlight = true;

        try {
            encoder.copyTextureToBuffer(
                    colorTexture,
                    readbackBuffer,
                    0L,
                    () -> finishReadback(encoder, readbackBuffer, pixelSize, renderedJobs),
                    0
            );
        } catch (Throwable t) {
            readbackInFlight = false;
            readbackBuffer.close();
            ETQuestEditorMod.LOGGER.warn("Failed to queue icon GPU readback", t);
            for (ItemJob failed : renderedJobs) {
                failed.future.complete(null);
            }
        }
    }

    private void finishReadback(
            CommandEncoder encoder,
            GpuBuffer readbackBuffer,
            int pixelSize,
            List<ItemJob> renderedJobs
    ) {
        List<int[]> slotPixels = new ArrayList<>(renderedJobs.size());
        try (GpuBuffer.MappedView mapped = encoder.mapBuffer(readbackBuffer, true, false)) {
            ByteBuffer data = mapped.data();
            for (int i = 0; i < renderedJobs.size(); i++) {
                int col = i % GRID_DIM;
                int row = i / GRID_DIM;
                int left = col * SLOT_SIZE;
                int top = row * SLOT_SIZE;

                int[] argb = new int[SLOT_SIZE * SLOT_SIZE];
                boolean anyVisible = false;
                for (int py = 0; py < SLOT_SIZE; py++) {
                    // OpenGL textures are bottom-up: top-down row (top + py) -> GL row (ATLAS_SIZE - 1 - (top + py))
                    int glY = ATLAS_SIZE - 1 - (top + py);
                    int dstRow = py * SLOT_SIZE;
                    for (int px = 0; px < SLOT_SIZE; px++) {
                        int glX = left + px;
                        int abgr = data.getInt((glX + glY * ATLAS_SIZE) * pixelSize);
                        int pixel = PngEncoder.unpremultiplyAbgrToArgb(abgr);
                        if ((pixel >>> 24) != 0) {
                            anyVisible = true;
                        }
                        argb[dstRow + px] = pixel;
                    }
                }
                slotPixels.add(anyVisible ? argb : null);
            }
        } catch (Throwable t) {
            ETQuestEditorMod.LOGGER.warn("Failed reading icon pixels from GPU buffer", t);
            for (ItemJob job : renderedJobs) {
                job.future.complete(null);
            }
            return;
        } finally {
            readbackBuffer.close();
            readbackInFlight = false;
        }

        // Encode PNGs off the render thread
        for (int i = 0; i < renderedJobs.size(); i++) {
            ItemJob job = renderedJobs.get(i);
            int[] argb = slotPixels.get(i);
            if (argb == null) {
                job.future.complete(null);
                continue;
            }
            pngEncoderPool.execute(() -> {
                try {
                    job.future.complete(PngEncoder.encodeArgb(SLOT_SIZE, SLOT_SIZE, argb));
                } catch (IOException | RuntimeException e) {
                    job.future.complete(null);
                }
            });
        }
    }

    private void ensureGpuResources() {
        if (colorTexture != null) {
            return;
        }
        GpuDevice device = RenderSystem.getDevice();
        int colorUsage = GpuTexture.USAGE_COPY_DST
                | GpuTexture.USAGE_COPY_SRC
                | GpuTexture.USAGE_TEXTURE_BINDING
                | GpuTexture.USAGE_RENDER_ATTACHMENT;
        int depthUsage = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_RENDER_ATTACHMENT;

        colorTexture = device.createTexture("ETQuest icon atlas", colorUsage, TextureFormat.RGBA8, ATLAS_SIZE, ATLAS_SIZE, 1, 1);
        colorTextureView = device.createTextureView(colorTexture);
        depthTexture = device.createTexture("ETQuest icon depth", depthUsage, TextureFormat.DEPTH32, ATLAS_SIZE, ATLAS_SIZE, 1, 1);
        depthTextureView = device.createTextureView(depthTexture);
        projectionMatrixBuffer = new ProjectionMatrixBuffer("et_quest_icons");
    }

    @Override
    public void close() {
        ItemJob ij;
        while ((ij = itemQueue.poll()) != null) {
            ij.future.complete(null);
        }
        FluidJob fj;
        while ((fj = fluidQueue.poll()) != null) {
            fj.future.complete(null);
        }
        if (colorTextureView != null) {
            colorTextureView.close();
            colorTextureView = null;
        }
        if (colorTexture != null) {
            colorTexture.close();
            colorTexture = null;
        }
        if (depthTextureView != null) {
            depthTextureView.close();
            depthTextureView = null;
        }
        if (depthTexture != null) {
            depthTexture.close();
            depthTexture = null;
        }
        if (projectionMatrixBuffer != null) {
            projectionMatrixBuffer.close();
            projectionMatrixBuffer = null;
        }
        pngEncoderPool.shutdownNow();
    }
}
