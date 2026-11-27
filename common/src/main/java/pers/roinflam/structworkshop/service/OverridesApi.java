package pers.roinflam.structworkshop.service;

import com.google.gson.JsonObject;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.Structure;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.FitChoice;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.overrides.SubRule;

/** 对原版和其它模组结构的改动表（overrides.json）。实现是 overrides 模块。 */
public interface OverridesApi {
    // 前六个任何线程都能调，读的是不可变快照

    /** 没有记录 = DEFAULT。 */
    FitChoice terrainFit(ResourceLocation structureId);

    OverridesSnapshot snapshot();

    /** 单设优先，否则全局倍率。 */
    float setScale(ResourceLocation setId);

    /** entryScale 为 -1 表示跟随；spacing.own 关着且没单设时返回 1。 */
    float ownScale(float entryScale);

    boolean ringsScaled();

    @Nullable SubRule substituteRule(Holder<Structure> carrier);

    // 下面只在服务端主线程

    EditResult submit(ServerPlayer by, NativeKind kind, ResourceLocation id, long baseRev, boolean force,
                      JsonObject changes);

    EditResult submitInternal(NativeKind kind, ResourceLocation id, JsonObject changes);

    // 监听登记在 SwServices：可能在实现装上之前就有人登记，挂在 NOOP 上会丢
    default void addListener(Consumer<OverridesSnapshot> onChanged) {
        SwServices.addOverridesListener(onChanged);
    }

    OverridesApi NOOP = new OverridesApi() {
        @Override
        public FitChoice terrainFit(ResourceLocation structureId) {
            return FitChoice.DEFAULT;
        }

        @Override
        public OverridesSnapshot snapshot() {
            return OverridesSnapshot.EMPTY;
        }

        @Override
        public float setScale(ResourceLocation setId) {
            return 1f;
        }

        @Override
        public float ownScale(float entryScale) {
            return entryScale >= 0 ? entryScale : 1f;
        }

        @Override
        public boolean ringsScaled() {
            return false;
        }

        @Override
        public @Nullable SubRule substituteRule(Holder<Structure> carrier) {
            return null;
        }

        @Override
        public EditResult submit(ServerPlayer by, NativeKind kind, ResourceLocation id, long baseRev, boolean force,
                                 JsonObject changes) {
            return EditResult.UNAVAILABLE;
        }

        @Override
        public EditResult submitInternal(NativeKind kind, ResourceLocation id, JsonObject changes) {
            return EditResult.UNAVAILABLE;
        }
    };
}
