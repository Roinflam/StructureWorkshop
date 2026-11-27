package pers.roinflam.structworkshop.data;

/** 结构集的摆放方式：原地可改的随机分布、自己另存间距的随机分布、环形、其它。序号直接上网络，只往末尾加。 */
public enum PlacementKind {
    RANDOM_SPREAD, RANDOM_SPREAD_OWN, RINGS, OTHER
}
