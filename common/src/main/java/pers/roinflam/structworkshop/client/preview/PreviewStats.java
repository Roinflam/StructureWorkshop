package pers.roinflam.structworkshop.client.preview;

/**
 * 烘焙时顺手数出来的计数，保存框（客户端世界快照）拿去显示「12 × 8 × 15 · 1,204 块 · 6 个方块实体」这类文字。
 *
 * @param blocks         非空气方块数
 * @param blockEntities  带方块实体的方块数
 * @param containers     容器（箱子、桶这类有物品栏的）数
 * @param commandBlocks  命令方块数（保存时会被去掉）
 * @param suggestedSink  建议的嵌入层数：从最底层往上数，连续「这一层 ≥ 80% 是实心方块」的层数
 * @param entities       实体数（不含玩家）
 * @param missingKinds   认不出的方块种数
 * @param unloaded       有没有没加载的区块（按空气算了）
 */
public record PreviewStats(long blocks, int blockEntities, int containers, int commandBlocks, int suggestedSink,
                           int entities, int missingKinds, boolean unloaded) {
}
