package pers.roinflam.structworkshop.template;

import java.time.Instant;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** 模板的来源信息：谁、什么时候、从哪个维度哪个位置抓的，以及当前游戏里认不出的方块名。 */
public record TemplateMeta(String author, Instant created, ResourceLocation sourceDim, BlockPos sourceMin,
                           List<String> missingBlocks) {
    public static final TemplateMeta EMPTY = new TemplateMeta("", Instant.EPOCH, ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
            BlockPos.ZERO, List.of());

    public TemplateMeta withMissingBlocks(List<String> v) {
        return new TemplateMeta(author, created, sourceDim, sourceMin, v);
    }
}
