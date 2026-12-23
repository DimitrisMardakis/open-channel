package dev.openchannel.radio;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ScrambleSeal extends SavedData {
    private static final String NAME = "openchannel_scramble_seal";
    private static final String TAG_KEY = "key";
    private static final int KEY_BYTES = 16;
    private static final int MARK = 0x0C5C4A3B;
    private static final int MOST_KEPT = 4096;
    private static final SavedData.Factory<ScrambleSeal> FACTORY =
            new SavedData.Factory<>(ScrambleSeal::new, ScrambleSeal::load);

    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, ScrambleCode> opened = new ConcurrentHashMap<>();
    private final byte[] key;

    public ScrambleSeal() {
        key = new byte[KEY_BYTES];
        random.nextBytes(key);
        setDirty();
    }

    private ScrambleSeal(byte[] key) {
        this.key = key.clone();
    }

    public static ScrambleSeal of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static ScrambleSeal load(CompoundTag tag, HolderLookup.Provider registries) {
        byte[] key = tag.getByteArray(TAG_KEY);
        return key.length == KEY_BYTES ? new ScrambleSeal(key) : new ScrambleSeal();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putByteArray(TAG_KEY, key);
        return tag;
    }

    @Nullable
    public UUID close(ScrambleCode code) {
        if (code.isNone()) return null;
        ByteBuffer plain = ByteBuffer.allocate(KEY_BYTES).putLong(random.nextLong()).putInt(MARK).putInt(code.value());
        ByteBuffer sealed = ByteBuffer.wrap(run(Cipher.ENCRYPT_MODE, plain.array()));
        return new UUID(sealed.getLong(), sealed.getLong());
    }

    public ScrambleCode open(@Nullable UUID sealed) {
        if (sealed == null) return ScrambleCode.NONE;
        ScrambleCode known = opened.get(sealed);
        if (known != null) return known;
        ByteBuffer plain = ByteBuffer.wrap(run(Cipher.DECRYPT_MODE, ByteBuffer.allocate(KEY_BYTES)
                .putLong(sealed.getMostSignificantBits()).putLong(sealed.getLeastSignificantBits()).array()));
        plain.getLong();
        boolean ours = plain.getInt() == MARK;
        int value = plain.getInt();
        ScrambleCode code = ours && value >= 0 && value <= ScrambleCode.MOST ? new ScrambleCode(value) : ScrambleCode.NONE;
        if (opened.size() >= MOST_KEPT) opened.clear();
        opened.put(sealed, code);
        return code;
    }

    private byte[] run(int mode, byte[] block) {
        try {
            Cipher cipher = Cipher.getInstance("AES/ECB/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"));
            return cipher.doFinal(block);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Can't seal a scrambler code", e);
        }
    }
}
