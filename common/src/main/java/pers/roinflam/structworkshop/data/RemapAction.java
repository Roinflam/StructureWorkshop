package pers.roinflam.structworkshop.data;

public enum RemapAction {
    /** 调色板里留着原名，放置时当空位；装上对应模组后恢复。默认。 */
    KEEP,
    /** 那些格变成空位（structure_void），放置时跳过，不挖成空气。 */
    VOID,
    REPLACE
}
