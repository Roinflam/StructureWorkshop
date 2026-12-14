package pers.roinflam.structworkshop.overrides;

import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.WorkshopStage;

public record SubRule(ResourceLocation original, String entryId, WorkshopStage stage) {
}
