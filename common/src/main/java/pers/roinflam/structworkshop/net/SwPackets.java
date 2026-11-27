package pers.roinflam.structworkshop.net;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.network.FriendlyByteBuf;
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
import pers.roinflam.structworkshop.net.s2c.S2CCategories;
import pers.roinflam.structworkshop.net.s2c.S2CCategoryResult;
import pers.roinflam.structworkshop.net.s2c.S2CContainers;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CEntryDetail;
import pers.roinflam.structworkshop.net.s2c.S2CEstimateResult;
import pers.roinflam.structworkshop.net.s2c.S2CHello;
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
import pers.roinflam.structworkshop.net.s2c.S2COpenScreen;
import pers.roinflam.structworkshop.net.s2c.S2CPlaceResult;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;
import pers.roinflam.structworkshop.net.s2c.S2CRemapProbe;
import pers.roinflam.structworkshop.net.s2c.S2CRemapResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.net.s2c.S2CSaveResult;
import pers.roinflam.structworkshop.net.s2c.S2CSelection;
import pers.roinflam.structworkshop.net.s2c.S2CTerrainFitState;
import pers.roinflam.structworkshop.net.s2c.S2CToast;
import pers.roinflam.structworkshop.net.s2c.S2CTransferAbort;
import pers.roinflam.structworkshop.net.s2c.S2CTransferBegin;
import pers.roinflam.structworkshop.net.s2c.S2CTransferPart;
import pers.roinflam.structworkshop.platform.PacketDef;

/**
 * 全部包的登记表，各加载器照这张表登记。id 就是线上的序号：只往末尾追加，已有的序号、方向、名字都不能改，
 * 改了旧客户端要么解错包、要么当成对方没装。客户端行为变了就升 {@link pers.roinflam.structworkshop.core.SwIds#PROTOCOL}。
 */
public final class SwPackets {
    public static final List<PacketDef<?>> ALL = List.of(
            c2s(0, "set_point", C2SSetPoint.class, C2SSetPoint::write, C2SSetPoint::read, C2SSetPoint::handle),
            c2s(1, "selection_op", C2SSelectionOp.class, C2SSelectionOp::write, C2SSelectionOp::read, C2SSelectionOp::handle),
            c2s(2, "panel", C2SPanel.class, C2SPanel::write, C2SPanel::read, C2SPanel::handle),
            c2s(3, "list_request", C2SListRequest.class, C2SListRequest::write, C2SListRequest::read, C2SListRequest::handle),
            c2s(4, "entry_request", C2SEntryRequest.class, C2SEntryRequest::write, C2SEntryRequest::read, C2SEntryRequest::handle),
            c2s(5, "entry_edit", C2SEntryEdit.class, C2SEntryEdit::write, C2SEntryEdit::read, C2SEntryEdit::handle),
            c2s(6, "entry_action", C2SEntryAction.class, C2SEntryAction::write, C2SEntryAction::read, C2SEntryAction::handle),
            c2s(7, "batch_edit", C2SBatchEdit.class, C2SBatchEdit::write, C2SBatchEdit::read, C2SBatchEdit::handle),
            c2s(8, "save_request", C2SSaveRequest.class, C2SSaveRequest::write, C2SSaveRequest::read, C2SSaveRequest::handle),
            c2s(9, "template_request", C2STemplateRequest.class, C2STemplateRequest::write, C2STemplateRequest::read, C2STemplateRequest::handle),
            c2s(10, "test_place", C2STestPlace.class, C2STestPlace::write, C2STestPlace::read, C2STestPlace::handle),
            c2s(11, "undo", C2SUndo.class, C2SUndo::write, C2SUndo::read, C2SUndo::handle),
            c2s(12, "locate", C2SLocate.class, C2SLocate::write, C2SLocate::read, C2SLocate::handle),
            c2s(13, "estimate", C2SEstimate.class, C2SEstimate::write, C2SEstimate::read, C2SEstimate::handle),
            c2s(14, "cancel", C2SCancel.class, C2SCancel::write, C2SCancel::read, C2SCancel::handle),
            c2s(15, "lookup", C2SLookup.class, C2SLookup::write, C2SLookup::read, C2SLookup::handle),
            c2s(16, "upload_begin", C2SUploadBegin.class, C2SUploadBegin::write, C2SUploadBegin::read, C2SUploadBegin::handle),
            c2s(17, "upload_part", C2SUploadPart.class, C2SUploadPart::write, C2SUploadPart::read, C2SUploadPart::handle),
            s2c(18, "hello", S2CHello.class, S2CHello::write, S2CHello::read, S2CHello::handle),
            s2c(19, "selection", S2CSelection.class, S2CSelection::write, S2CSelection::read, S2CSelection::handle),
            s2c(20, "library_list", S2CLibraryList.class, S2CLibraryList::write, S2CLibraryList::read, S2CLibraryList::handle),
            s2c(21, "library_changed", S2CLibraryChanged.class, S2CLibraryChanged::write, S2CLibraryChanged::read, S2CLibraryChanged::handle),
            s2c(22, "entry_detail", S2CEntryDetail.class, S2CEntryDetail::write, S2CEntryDetail::read, S2CEntryDetail::handle),
            s2c(23, "edit_result", S2CEditResult.class, S2CEditResult::write, S2CEditResult::read, S2CEditResult::handle),
            s2c(24, "save_result", S2CSaveResult.class, S2CSaveResult::write, S2CSaveResult::read, S2CSaveResult::handle),
            s2c(25, "transfer_begin", S2CTransferBegin.class, S2CTransferBegin::write, S2CTransferBegin::read, S2CTransferBegin::handle),
            s2c(26, "transfer_part", S2CTransferPart.class, S2CTransferPart::write, S2CTransferPart::read, S2CTransferPart::handle),
            s2c(27, "transfer_abort", S2CTransferAbort.class, S2CTransferAbort::write, S2CTransferAbort::read, S2CTransferAbort::handle),
            s2c(28, "place_result", S2CPlaceResult.class, S2CPlaceResult::write, S2CPlaceResult::read, S2CPlaceResult::handle),
            s2c(29, "locate_result", S2CLocateResult.class, S2CLocateResult::write, S2CLocateResult::read, S2CLocateResult::handle),
            s2c(30, "estimate_result", S2CEstimateResult.class, S2CEstimateResult::write, S2CEstimateResult::read, S2CEstimateResult::handle),
            s2c(31, "lookup", S2CLookup.class, S2CLookup::write, S2CLookup::read, S2CLookup::handle),
            s2c(32, "progress", S2CProgress.class, S2CProgress::write, S2CProgress::read, S2CProgress::handle),
            s2c(33, "toast", S2CToast.class, S2CToast::write, S2CToast::read, S2CToast::handle),
            s2c(34, "open_screen", S2COpenScreen.class, S2COpenScreen::write, S2COpenScreen::read, S2COpenScreen::handle),
            s2c(35, "request_failed", S2CRequestFailed.class, S2CRequestFailed::write, S2CRequestFailed::read, S2CRequestFailed::handle),
            c2s(36, "category_op", C2SCategoryOp.class, C2SCategoryOp::write, C2SCategoryOp::read, C2SCategoryOp::handle),
            s2c(37, "categories", S2CCategories.class, S2CCategories::write, S2CCategories::read, S2CCategories::handle),
            s2c(38, "category_result", S2CCategoryResult.class, S2CCategoryResult::write, S2CCategoryResult::read, S2CCategoryResult::handle),
            c2s(39, "containers", C2SContainers.class, C2SContainers::write, C2SContainers::read, C2SContainers::handle),
            s2c(40, "containers", S2CContainers.class, S2CContainers::write, S2CContainers::read, S2CContainers::handle),
            c2s(41, "remap_probe", C2SRemapProbe.class, C2SRemapProbe::write, C2SRemapProbe::read, C2SRemapProbe::handle),
            s2c(42, "remap_probe", S2CRemapProbe.class, S2CRemapProbe::write, S2CRemapProbe::read, S2CRemapProbe::handle),
            c2s(43, "remap_apply", C2SRemapApply.class, C2SRemapApply::write, C2SRemapApply::read, C2SRemapApply::handle),
            s2c(44, "remap_result", S2CRemapResult.class, S2CRemapResult::write, S2CRemapResult::read, S2CRemapResult::handle),
            c2s(45, "native_list", C2SNativeList.class, C2SNativeList::write, C2SNativeList::read, C2SNativeList::handle),
            s2c(46, "native_list", S2CNativeList.class, S2CNativeList::write, S2CNativeList::read, S2CNativeList::handle),
            c2s(47, "native_detail", C2SNativeDetail.class, C2SNativeDetail::write, C2SNativeDetail::read, C2SNativeDetail::handle),
            s2c(48, "native_detail", S2CNativeDetail.class, S2CNativeDetail::write, S2CNativeDetail::read, S2CNativeDetail::handle),
            c2s(49, "native_edit", C2SNativeEdit.class, C2SNativeEdit::write, C2SNativeEdit::read, C2SNativeEdit::handle),
            s2c(50, "native_edit_result", S2CNativeEditResult.class, S2CNativeEditResult::write, S2CNativeEditResult::read, S2CNativeEditResult::handle),
            s2c(51, "native_changed", S2CNativeChanged.class, S2CNativeChanged::write, S2CNativeChanged::read, S2CNativeChanged::handle),
            s2c(52, "native_state", S2CNativeState.class, S2CNativeState::write, S2CNativeState::read, S2CNativeState::handle),
            c2s(53, "native_action", C2SNativeAction.class, C2SNativeAction::write, C2SNativeAction::read, C2SNativeAction::handle),
            s2c(54, "native_action_result", S2CNativeActionResult.class, S2CNativeActionResult::write, S2CNativeActionResult::read, S2CNativeActionResult::handle),
            c2s(55, "native_templates", C2SNativeTemplates.class, C2SNativeTemplates::write, C2SNativeTemplates::read, C2SNativeTemplates::handle),
            s2c(56, "native_templates", S2CNativeTemplates.class, S2CNativeTemplates::write, S2CNativeTemplates::read, S2CNativeTemplates::handle),
            c2s(57, "terrain_fit_set", C2STerrainFitSet.class, C2STerrainFitSet::write, C2STerrainFitSet::read, C2STerrainFitSet::handle),
            s2c(58, "terrain_fit_state", S2CTerrainFitState.class, S2CTerrainFitState::write, S2CTerrainFitState::read, S2CTerrainFitState::handle),
            c2s(59, "native_preview", C2SNativePreview.class, C2SNativePreview::write, C2SNativePreview::read, C2SNativePreview::handle));

    private static final Map<Class<?>, PacketDef<?>> BY_TYPE = new HashMap<>();

    static {
        for (int i = 0; i < ALL.size(); i++) {
            PacketDef<?> def = ALL.get(i);
            if (def.id() != i || BY_TYPE.put(def.type(), def) != null) {
                throw new IllegalStateException("packet table broken at " + i + ": " + def.name());
            }
        }
    }

    private SwPackets() {
    }

    /** 按包对象找它那一行；不是登记过的包抛异常。 */
    @SuppressWarnings("unchecked")
    public static <T> PacketDef<T> of(T packet) {
        PacketDef<?> def = BY_TYPE.get(packet.getClass());
        if (def == null) {
            throw new IllegalArgumentException("not a registered packet: " + packet.getClass().getName());
        }
        return (PacketDef<T>) def;
    }

    private static <T> PacketDef<T> c2s(int id, String name, Class<T> type, BiConsumer<T, FriendlyByteBuf> writer,
                                        Function<FriendlyByteBuf, T> reader, BiConsumer<T, ServerPlayer> handler) {
        return new PacketDef<>(id, name, type, PacketDef.Flow.TO_SERVER, writer, reader, handler, null);
    }

    private static <T> PacketDef<T> s2c(int id, String name, Class<T> type, BiConsumer<T, FriendlyByteBuf> writer,
                                        Function<FriendlyByteBuf, T> reader, Consumer<T> handler) {
        return new PacketDef<>(id, name, type, PacketDef.Flow.TO_CLIENT, writer, reader, null, handler);
    }
}
