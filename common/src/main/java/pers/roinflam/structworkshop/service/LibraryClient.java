package pers.roinflam.structworkshop.service;

import pers.roinflam.structworkshop.net.s2c.S2CCategories;
import pers.roinflam.structworkshop.net.s2c.S2CCategoryResult;
import pers.roinflam.structworkshop.net.s2c.S2CContainers;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CEntryDetail;
import pers.roinflam.structworkshop.net.s2c.S2CEstimateResult;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryChanged;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryList;
import pers.roinflam.structworkshop.net.s2c.S2CLocateResult;
import pers.roinflam.structworkshop.net.s2c.S2CLookup;
import pers.roinflam.structworkshop.net.s2c.S2CNativeActionResult;
import pers.roinflam.structworkshop.net.s2c.S2CNativeChanged;
import pers.roinflam.structworkshop.net.s2c.S2CNativeDetail;
import pers.roinflam.structworkshop.net.s2c.S2CNativeEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CNativeList;
import pers.roinflam.structworkshop.net.s2c.S2CNativeState;
import pers.roinflam.structworkshop.net.s2c.S2CNativeTemplates;
import pers.roinflam.structworkshop.net.s2c.S2CPlaceResult;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;
import pers.roinflam.structworkshop.net.s2c.S2CRemapProbe;
import pers.roinflam.structworkshop.net.s2c.S2CRemapResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.net.s2c.S2CSaveResult;
import pers.roinflam.structworkshop.net.s2c.S2CTerrainFitState;

/**
 * 客户端接收库相关回包的接口（结构库界面实现）。带 reqId 的回包先经 ClientRequests.dispatch，
 * 没有人登记回调的才到这里。
 */
public interface LibraryClient {
    void onList(S2CLibraryList m);

    void onChanged(S2CLibraryChanged m);

    void onEntryDetail(S2CEntryDetail m);

    void onEditResult(S2CEditResult m);

    void onSaveResult(S2CSaveResult m);

    void onPlaceResult(S2CPlaceResult m);

    void onLocateResult(S2CLocateResult m);

    void onEstimate(S2CEstimateResult m);

    void onLookup(S2CLookup m);

    void onProgress(S2CProgress m);

    void onRequestFailed(S2CRequestFailed m);

    /** 分类表（订阅时、表变了、配置热改后推来）。 */
    default void onCategories(S2CCategories m) {
    }

    /** 没有发起方认领的分类操作回包。 */
    default void onCategoryResult(S2CCategoryResult m) {
    }

    /** 容器清单（设计 15.3）没有发起方认领时（发起方已经关了）收到，默认丢掉。 */
    default void onContainers(S2CContainers m) {
    }

    /** 缺失方块探测、应用的回包没有发起方认领时（导入框已经关了）收到，默认丢掉。 */
    default void onRemapProbe(S2CRemapProbe m) {
    }

    default void onRemapResult(S2CRemapResult m) {
    }

    // 游戏内结构（设计 17.7）和地形贴合（第十九节）
    default void onNativeList(S2CNativeList m) {
    }

    default void onNativeDetail(S2CNativeDetail m) {
    }

    default void onNativeEditResult(S2CNativeEditResult m) {
    }

    default void onNativeChanged(S2CNativeChanged m) {
    }

    default void onNativeState(S2CNativeState m) {
    }

    default void onNativeActionResult(S2CNativeActionResult m) {
    }

    default void onNativeTemplates(S2CNativeTemplates m) {
    }

    default void onTerrainFitState(S2CTerrainFitState m) {
    }

    LibraryClient NOOP = new LibraryClient() {
        @Override
        public void onList(S2CLibraryList m) {
        }

        @Override
        public void onChanged(S2CLibraryChanged m) {
        }

        @Override
        public void onEntryDetail(S2CEntryDetail m) {
        }

        @Override
        public void onEditResult(S2CEditResult m) {
        }

        @Override
        public void onSaveResult(S2CSaveResult m) {
        }

        @Override
        public void onPlaceResult(S2CPlaceResult m) {
        }

        @Override
        public void onLocateResult(S2CLocateResult m) {
        }

        @Override
        public void onEstimate(S2CEstimateResult m) {
        }

        @Override
        public void onLookup(S2CLookup m) {
        }

        @Override
        public void onProgress(S2CProgress m) {
        }

        @Override
        public void onRequestFailed(S2CRequestFailed m) {
        }
    };
}
