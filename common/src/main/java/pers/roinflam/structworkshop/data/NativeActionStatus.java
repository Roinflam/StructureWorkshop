package pers.roinflam.structworkshop.data;

/** 游戏内结构操作的结果。序号直接上网络，只往末尾加。 */
public enum NativeActionStatus {
    OK, NEED_CONFIRM, MISMATCH, DENIED, NOT_FOUND, INVALID, BLOCKED, UNLOADED, TOO_BIG, UNAVAILABLE, ERROR
}
