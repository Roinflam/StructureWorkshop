package pers.roinflam.structworkshop.overrides;

import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.WorkshopStage;

/** 一个承载结构顶替的是哪个游戏结构、放库里哪个条目。 */
public record SubRule(ResourceLocation original, String entryId, WorkshopStage stage) {
}
