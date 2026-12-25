package com.example.wardenbond;

import java.util.UUID;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

public class BondData {
    public enum Mode {
        FOLLOW("Следовать"), GUARD("Охранять место"), HUNT("Охота");
        public final String title;
        Mode(String title) { this.title = title; }
    }

    public static final int MAX_LEVEL = 10;

    public UUID owner;          // игрок, с которым строится связь
    public boolean tamed;
    public int trust;           // 0..100
    public int level = 1;
    public int xp;
    public Mode mode = Mode.FOLLOW;
    public Vec3 guardPos = Vec3.ZERO;

    // временные значения, не сохраняются
    public int feedCooldown, attackCooldown, boomCooldown, echoCooldown;

    public int xpToNext() { return level * 60; }

    public void addTrust(int amount) { trust = Math.max(0, Math.min(100, trust + amount)); }

    /** Возвращает true, если уровень повысился. */
    public boolean addXp(int amount) {
        if (level >= MAX_LEVEL) return false;
        xp += amount;
        boolean up = false;
        while (level < MAX_LEVEL && xp >= xpToNext()) {
            xp -= xpToNext();
            level++;
            up = true;
        }
        return up;
    }

    public void save(ValueOutput out) {
        if (owner != null) out.putString("wb_owner", owner.toString());
        out.putBoolean("wb_tamed", tamed);
        out.putInt("wb_trust", trust);
        out.putInt("wb_level", level);
        out.putInt("wb_xp", xp);
        out.putString("wb_mode", mode.name());
        out.putDouble("wb_x", guardPos.x);
        out.putDouble("wb_y", guardPos.y);
        out.putDouble("wb_z", guardPos.z);
    }

    public void load(ValueInput in) {
        String id = in.getStringOr("wb_owner", "");
        owner = id.isEmpty() ? null : UUID.fromString(id);
        tamed = in.getBooleanOr("wb_tamed", false);
        trust = in.getIntOr("wb_trust", 0);
        level = in.getIntOr("wb_level", 1);
        xp = in.getIntOr("wb_xp", 0);
        mode = Mode.valueOf(in.getStringOr("wb_mode", "FOLLOW"));
        guardPos = new Vec3(in.getDoubleOr("wb_x", 0), in.getDoubleOr("wb_y", 0), in.getDoubleOr("wb_z", 0));
    }
}
