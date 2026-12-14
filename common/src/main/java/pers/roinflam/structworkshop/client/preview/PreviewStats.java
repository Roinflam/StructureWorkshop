package pers.roinflam.structworkshop.client.preview;

// suggestedSink：从最底层往上数，连续「这一层 ≥ 80% 是实心方块」的层数。
// unloaded：有区块没加载，按空气算了；commandBlocks 保存时会被去掉
public record PreviewStats(long blocks, int blockEntities, int containers, int commandBlocks, int suggestedSink,
                           int entities, int missingKinds, boolean unloaded) {
}
