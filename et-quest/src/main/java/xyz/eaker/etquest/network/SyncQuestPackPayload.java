package xyz.eaker.etquest.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.io.QuestPackLoader;
import xyz.eaker.etquest.model.QuestPackSnapshot;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * S2C full quest pack snapshot payload (GZIP-compressed JSON with RegistryOps Data Component support).
 */
public record SyncQuestPackPayload(byte[] compressedJson) implements CustomPacketPayload {
    public static final Type<SyncQuestPackPayload> TYPE = new Type<>(ETQuestMod.id("sync_quest_pack"));

    public static final StreamCodec<ByteBuf, SyncQuestPackPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.byteArray(2 * 1024 * 1024),
            SyncQuestPackPayload::compressedJson,
            SyncQuestPackPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static SyncQuestPackPayload fromSnapshot(QuestPackSnapshot snapshot) {
        return fromSnapshot(snapshot, null);
    }

    public static SyncQuestPackPayload fromSnapshot(QuestPackSnapshot snapshot, HolderLookup.Provider registries) {
        JsonElement json = QuestPackSnapshot.Serialized.CODEC
                .encodeStart(QuestPackLoader.jsonOps(registries), snapshot.toSerialized())
                .getOrThrow(msg -> new IllegalStateException("Failed to encode quest pack for sync: " + msg));
        byte[] raw = QuestPackLoader.GSON.toJson(json).getBytes(StandardCharsets.UTF_8);
        return new SyncQuestPackPayload(gzip(raw));
    }

    public QuestPackSnapshot toSnapshot() {
        return toSnapshot(null);
    }

    public QuestPackSnapshot toSnapshot(HolderLookup.Provider registries) {
        byte[] raw = gunzip(compressedJson);
        JsonElement json = JsonParser.parseString(new String(raw, StandardCharsets.UTF_8));
        QuestPackSnapshot.Serialized serialized = QuestPackSnapshot.Serialized.CODEC
                .parse(QuestPackLoader.jsonOps(registries), json)
                .getOrThrow(msg -> new IllegalArgumentException("Failed to decode synced quest pack: " + msg));
        return serialized.toSnapshot();
    }

    private static byte[] gzip(byte[] data) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
            gzip.write(data);
            gzip.finish();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to gzip quest pack payload", e);
        }
    }

    private static byte[] gunzip(byte[] compressed) {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(compressed);
             GZIPInputStream gzip = new GZIPInputStream(bais)) {
            return gzip.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to gunzip quest pack payload", e);
        }
    }
}
