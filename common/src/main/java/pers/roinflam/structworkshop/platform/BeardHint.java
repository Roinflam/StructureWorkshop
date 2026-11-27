package pers.roinflam.structworkshop.platform;

import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;

/** 部件自己决定怎么和地形融合。方法名和签名同 Forge 的 PieceBeardifierModifier，同一个类可以一并实现两者。 */
public interface BeardHint {
    BoundingBox getBeardifierBox();

    TerrainAdjustment getTerrainAdjustment();

    int getGroundLevelDelta();
}
