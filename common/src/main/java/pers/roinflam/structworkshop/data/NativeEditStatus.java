package pers.roinflam.structworkshop.data;

/** 游戏内结构修改的结果。序号直接上网络，只往末尾加。 */
public enum NativeEditStatus {
    OK, MERGED, CONFLICT, INVALID, DENIED, NOT_FOUND, UNAVAILABLE, BUSY
}
