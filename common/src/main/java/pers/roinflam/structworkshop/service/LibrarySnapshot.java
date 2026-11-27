package pers.roinflam.structworkshop.service;

import java.util.List;
import java.util.Map;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 结构库在某一刻的不可变快照。usable 只收「启用、模板存在且读得出、没有错误级校验问题」的条目；
 * all 是库里全部条目（含停用的、有问题的），按 ID 索引。世界生成线程只读它，从不碰文件。
 */
public record LibrarySnapshot(long version, List<StructureEntry> usable, Map<String, StructureEntry> all) {
    public static final LibrarySnapshot EMPTY = new LibrarySnapshot(0L, List.of(), Map.of());
}
