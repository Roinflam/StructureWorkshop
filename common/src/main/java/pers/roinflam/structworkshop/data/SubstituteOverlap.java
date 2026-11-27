package pers.roinflam.structworkshop.data;

/** 整座顶替的建筑会压到邻近结构时怎么办（worldgen.substituteOverlap，设计 17.6）。 */
public enum SubstituteOverlap {
    /** 这一处照原样生成被顶替的原结构。 */
    ORIGINAL,
    /** 这一处什么都不生成。 */
    SKIP,
    /** 不检查，照旧放顶替的建筑。 */
    IGNORE
}
