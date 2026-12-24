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
    private static final String TAG_RSA = "rsa_keys";
    private static final int KEY_BYTES = 16;
    private static final int MARK = 0x0C5C4A3B;
    private static final int PACK = 100_000_000;
    private static final int OLD_PACK = 100_000;
    private static final int MOST_KEPT = 4096;
    private static final SavedData.Factory<ScrambleSeal> FACTORY =
            new SavedData.Factory<>(ScrambleSeal::new, ScrambleSeal::load);

    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, ScrambleCode> opened = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> rsa = new ConcurrentHashMap<>();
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
        ScrambleSeal seal = key.length == KEY_BYTES ? new ScrambleSeal(key) : new ScrambleSeal();
        CompoundTag keys = tag.getCompound(TAG_RSA);
        for (String name : keys.getAllKeys()) {
            try {
                seal.rsa.put(UUID.fromString(name), keys.getUUID(name));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return seal;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putByteArray(TAG_KEY, key);
        CompoundTag keys = new CompoundTag();
        rsa.forEach((sealed, raw) -> keys.putUUID(sealed.toString(), raw));
        tag.put(TAG_RSA, keys);
        return tag;
    }

    @Nullable
    public UUID close(ScrambleCode code) {
        if (code.isNone() || code.isChain()) return null;
        if (code.tier() == ScrambleCode.RSA) {
            UUID sealed = UUID.randomUUID();
            rsa.put(sealed, code.key());
            opened.put(sealed, code);
            setDirty();
            return sealed;
        }
        int packed = code.tier() * PACK + code.value();
        ByteBuffer plain = ByteBuffer.allocate(KEY_BYTES).putLong(random.nextLong()).putInt(MARK).putInt(packed);
        ByteBuffer sealed = ByteBuffer.wrap(run(Cipher.ENCRYPT_MODE, plain.array()));
        return new UUID(sealed.getLong(), sealed.getLong());
    }

    public ScrambleCode open(@Nullable UUID sealed) {
        if (sealed == null) return ScrambleCode.NONE;
        ScrambleCode known = opened.get(sealed);
        if (known != null) return known;
        UUID rsaKey = rsa.get(sealed);
        if (rsaKey != null) {
            ScrambleCode code = ScrambleCode.rsa(rsaKey);
            if (opened.size() >= MOST_KEPT) opened.clear();
            opened.put(sealed, code);
            return code;
        }
        ByteBuffer plain = ByteBuffer.wrap(run(Cipher.DECRYPT_MODE, ByteBuffer.allocate(KEY_BYTES)
                .putLong(sealed.getMostSignificantBits()).putLong(sealed.getLeastSignificantBits()).array()));
        plain.getLong();
        boolean ours = plain.getInt() == MARK;
        int packed = plain.getInt();
        ScrambleCode code = ours ? unpack(packed, PACK) : ScrambleCode.NONE;
        if (code.isNone() && ours) code = unpack(packed, OLD_PACK);
        if (opened.size() >= MOST_KEPT) opened.clear();
        opened.put(sealed, code);
        return code;
    }

    private static ScrambleCode unpack(int packed, int factor) {
        if (packed > 0 && packed <= ScrambleCode.MOST) return ScrambleCode.scrambler(packed);
        int tier = packed / factor, value = packed % factor;
        return (tier == ScrambleCode.SCRAMBLER || tier == ScrambleCode.CIPHER)
                && value >= 0 && value <= ScrambleCode.most(tier)
                ? new ScrambleCode(value, tier, null) : ScrambleCode.NONE;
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
