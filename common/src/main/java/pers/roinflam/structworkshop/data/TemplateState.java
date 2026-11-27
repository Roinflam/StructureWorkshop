package pers.roinflam.structworkshop.data;

/** 游戏内结构里一个模板的顶替状态。序号直接上网络，只往末尾加。 */
public enum TemplateState {
    ORIGINAL, REPLACED, BLOCKED, SOURCE_MISSING, ADDED, REMOVED
}
