package pers.roinflam.structworkshop.service;

import pers.roinflam.structworkshop.net.s2c.S2CTransferAbort;
import pers.roinflam.structworkshop.net.s2c.S2CTransferBegin;
import pers.roinflam.structworkshop.net.s2c.S2CTransferPart;

/** 客户端接收服务端分片传来的模板 / 导出文件（预览模块实现）。 */
public interface TemplateClient {
    void onBegin(S2CTransferBegin m);

    void onPart(S2CTransferPart m);

    void onAbort(S2CTransferAbort m);

    TemplateClient NOOP = new TemplateClient() {
        @Override
        public void onBegin(S2CTransferBegin m) {
        }

        @Override
        public void onPart(S2CTransferPart m) {
        }

        @Override
        public void onAbort(S2CTransferAbort m) {
        }
    };
}
