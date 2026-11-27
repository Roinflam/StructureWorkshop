package pers.roinflam.structworkshop.service;

import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.net.c2s.C2SBatchEdit;
import pers.roinflam.structworkshop.net.c2s.C2SCancel;
import pers.roinflam.structworkshop.net.c2s.C2SCategoryOp;
import pers.roinflam.structworkshop.net.c2s.C2SContainers;
import pers.roinflam.structworkshop.net.c2s.C2SEntryAction;
import pers.roinflam.structworkshop.net.c2s.C2SEntryEdit;
import pers.roinflam.structworkshop.net.c2s.C2SEntryRequest;
import pers.roinflam.structworkshop.net.c2s.C2SEstimate;
import pers.roinflam.structworkshop.net.c2s.C2SListRequest;
import pers.roinflam.structworkshop.net.c2s.C2SLocate;
import pers.roinflam.structworkshop.net.c2s.C2SLookup;
import pers.roinflam.structworkshop.net.c2s.C2SNativeAction;
import pers.roinflam.structworkshop.net.c2s.C2SNativeDetail;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.net.c2s.C2SNativeList;
import pers.roinflam.structworkshop.net.c2s.C2SNativePreview;
import pers.roinflam.structworkshop.net.c2s.C2SNativeTemplates;
import pers.roinflam.structworkshop.net.c2s.C2SPanel;
import pers.roinflam.structworkshop.net.c2s.C2SRemapApply;
import pers.roinflam.structworkshop.net.c2s.C2SRemapProbe;
import pers.roinflam.structworkshop.net.c2s.C2SSaveRequest;
import pers.roinflam.structworkshop.net.c2s.C2SSelectionOp;
import pers.roinflam.structworkshop.net.c2s.C2SSetPoint;
import pers.roinflam.structworkshop.net.c2s.C2STemplateRequest;
import pers.roinflam.structworkshop.net.c2s.C2STerrainFitSet;
import pers.roinflam.structworkshop.net.c2s.C2STestPlace;
import pers.roinflam.structworkshop.net.c2s.C2SUndo;
import pers.roinflam.structworkshop.net.c2s.C2SUploadBegin;
import pers.roinflam.structworkshop.net.c2s.C2SUploadPart;

/**
 * 服务端收到客户端包之后的处理，每个 C2S 包一个重载，sender 一定非空。实现是 library 模块。
 * 包类的 handle 只负责取出发送者再转到这里。
 */
public interface ServerNetHandler {
    void handle(ServerPlayer sender, C2SSetPoint msg);

    void handle(ServerPlayer sender, C2SSelectionOp msg);

    void handle(ServerPlayer sender, C2SPanel msg);

    void handle(ServerPlayer sender, C2SListRequest msg);

    void handle(ServerPlayer sender, C2SEntryRequest msg);

    void handle(ServerPlayer sender, C2SEntryEdit msg);

    void handle(ServerPlayer sender, C2SEntryAction msg);

    void handle(ServerPlayer sender, C2SBatchEdit msg);

    void handle(ServerPlayer sender, C2SSaveRequest msg);

    void handle(ServerPlayer sender, C2STemplateRequest msg);

    void handle(ServerPlayer sender, C2STestPlace msg);

    void handle(ServerPlayer sender, C2SUndo msg);

    void handle(ServerPlayer sender, C2SLocate msg);

    void handle(ServerPlayer sender, C2SEstimate msg);

    void handle(ServerPlayer sender, C2SCancel msg);

    void handle(ServerPlayer sender, C2SLookup msg);

    void handle(ServerPlayer sender, C2SUploadBegin msg);

    void handle(ServerPlayer sender, C2SUploadPart msg);

    void handle(ServerPlayer sender, C2SCategoryOp msg);

    void handle(ServerPlayer sender, C2SContainers msg);

    void handle(ServerPlayer sender, C2SRemapProbe msg);

    void handle(ServerPlayer sender, C2SRemapApply msg);

    void handle(ServerPlayer sender, C2SNativeList msg);

    void handle(ServerPlayer sender, C2SNativeDetail msg);

    void handle(ServerPlayer sender, C2SNativeEdit msg);

    void handle(ServerPlayer sender, C2SNativeAction msg);

    void handle(ServerPlayer sender, C2SNativeTemplates msg);

    void handle(ServerPlayer sender, C2STerrainFitSet msg);

    void handle(ServerPlayer sender, C2SNativePreview msg);

    ServerNetHandler NOOP = new ServerNetHandler() {
        @Override
        public void handle(ServerPlayer sender, C2SSetPoint msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SSelectionOp msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SPanel msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SListRequest msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SEntryRequest msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SEntryEdit msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SEntryAction msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SBatchEdit msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SSaveRequest msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2STemplateRequest msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2STestPlace msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SUndo msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SLocate msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SEstimate msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SCancel msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SLookup msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SUploadBegin msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SUploadPart msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SCategoryOp msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SContainers msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SRemapProbe msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SRemapApply msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SNativeList msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SNativeDetail msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SNativeEdit msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SNativeAction msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SNativeTemplates msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2STerrainFitSet msg) {
        }

        @Override
        public void handle(ServerPlayer sender, C2SNativePreview msg) {
        }
    };
}
