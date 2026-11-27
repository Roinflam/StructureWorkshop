package pers.roinflam.structworkshop.terrainfit;

/**
 * 一列的目标。ceil 是往上找薄壳底时最高能补到哪；cap 是盖住这一列的 piece 盒子的 minY − 1（没有时 MAX_VALUE），
 * 补完清草、放雪也不越过它，免得动到结构自己最底层的方块。
 */
public record ColumnTarget(int top, boolean fill, boolean skirt, int floor, int least, int ceil, int cap) {
}
