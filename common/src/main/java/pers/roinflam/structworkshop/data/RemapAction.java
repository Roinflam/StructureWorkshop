package pers.roinflam.structworkshop.data;

/** 缺失方块的三种处理（设计 15.4）：保留原样、换成别的方块、清空成空位。 */
public enum RemapAction {
    /** 调色板里留着原名，放置时当空位；装上对应模组后恢复。默认。 */
    KEEP,
    /** 那些格变成空位（structure_void），放置时跳过，不挖成空气。 */
    VOID,
    /** 调色板项换成目标方块。 */
    REPLACE
}
