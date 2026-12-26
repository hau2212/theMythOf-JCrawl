package themythofcrawl.ui;

import java.util.*;
import java.util.List;
import javax.swing.*;
import themythofcrawl.model.*;
import themythofcrawl.project.*;

class AuditList extends Audit {
    static void run() throws Exception {
        List<ApiGroup> g = e.groups(); ApiGroup first = g.isEmpty() ? null : find("/api/v1/users/15"), pay = g.isEmpty() ? null : find("/api/v1/payments/cards");
        // pages
        page("01a_thuthap_nhanh", () -> { tab("Thu thập"); ui.showView(0); ui.tick(true); ui.treeTab.tree.expandFolders(true); });
        if (first != null) page("01b_thuthap_nhanh_chon", () -> { tab("Thu thập"); ui.showView(0); ui.treeTab.tree.selectGroup(first); });
        page("01c_thuthap_thoigian", () -> { tab("Thu thập"); ui.showView(1); });
        page("01d_thuthap_bang", () -> { tab("Thu thập"); ui.showView(2); });
        if (first != null) page("01e_thuthap_bang_chon", () -> { tab("Thu thập"); ui.showView(2); ui.api.select(first, null); });
        page("02a_matran", () -> { tab("Ma trận"); ui.matrix.rebuild(); });
        page("02b_vaitro", () -> { tab("Vai trò"); if (e.roles().count() > 3) ui.roles.selectRole(3); });
        page("03a_tonghop", () -> tab("Đang chờ"));
        for (int i = 0; i < 4; i++) { int k = i; page("03b_canxuly_" + i, () -> { tab("Cần xử lý"); ui.places.show(PlacesPage.Part.values()[k], null); }); }
        page("03c_loi", () -> tab("Lỗi"));
        page("04a_tongquan", () -> ui.selectTab(ui.overviewPage.panel));
        page("04b_danhsach_tiendo", () -> { ui.selectTab(ui.listPage.panel); ui.listPage.view(ApiList.View.PROGRESS); });
        page("04b_danhsach_chitiet", () -> { ui.selectTab(ui.listPage.panel); if (ui.listPage.facts() != null && !ui.listPage.facts().data.rows().isEmpty()) ui.listPage.table.pick(ui.listPage.facts().data.rows().get(0).id); });
        page("04c_danhsach_file", () -> { ui.selectTab(ui.listPage.panel); ui.listPage.view(ApiList.View.FILE); });
        page("04c_danhsach_quyen", () -> { ui.selectTab(ui.listPage.panel); ui.listPage.view(ApiList.View.ACCESS); });
        page("04d_hoidap", () -> ui.selectTab(ui.qaPage.panel));
        page("04e_khachhang", () -> ui.selectTab(ui.clientPage.panel));
        page("04f_xuatfile", () -> ui.selectTab(ui.exportPage.panel));
        for (ServerPage.Tab t : ServerPage.Tab.values()) page("05_server_" + t.name().toLowerCase(Locale.ROOT), () -> { ui.selectTab(ui.server.panel); ui.server.tab(t); });
        page("05_server_chitiet", () -> { ui.selectTab(ui.server.panel); ui.server.tab(ServerPage.Tab.LIST); if (!ui.tracking.items().isEmpty()) ui.server.table.pick("s:" + ui.tracking.items().get(0).id()); });
        page("06_doichieu", () -> ui.selectTab(ui.comparePage.panel));
        page("06a_daylen", () -> ui.selectTab(ui.pushPage.panel));
        if (!g.isEmpty()) page("06b_danhsachday", () -> { ui.addToPushList(LoggerExportDialog.fromGroups(g.subList(0, 6))); ui.openPushList(); });
        for (Setting.Part part : Setting.Part.values()) page("07a_caidat_" + part.name().toLowerCase(Locale.ROOT), () -> ui.settings.go(part));
        for (Setting.Part part : Setting.Part.values()) if (!part.support()) page("07b_caidat_het_" + part.name().toLowerCase(Locale.ROOT), () -> { ui.settings.go(part); ui.settings.rare(true); });
        page("07c_nhatky_api", () -> { ui.settings.go(Setting.Part.LOG); ui.settings.log.groups(true); }); page("07c_nhatky_chitiet", () -> { ui.settings.log.groups(false); ui.settings.log.table.pick(ui.settings.log.table.ids().get(0)); });
        page("07d_tim", () -> { ui.settings.go(Setting.Part.CATCH); ui.settings.rare(false); ui.settings.search.setText("excel"); }); page("07d_tim_khong_co", () -> ui.settings.search.setText("xyzt")); edt(() -> ui.settings.search.setText(""));
        page("08a_timnhanh", () -> { tab("Thu thập"); ui.showView(0); ui.spotlight.open(); ui.spotlight.searchField().setText("xuất"); });
        // menus
        for (String m : List.of("destination", "todo", "status", "project")) menu("M1_" + m, () -> { tab("Thu thập"); return call(ui.top.menus, m); }); menu("M1_thugon", () -> call(ui.top, "menu"));
        if (first != null) { edt(() -> { tab("Thu thập"); ui.showView(2); ui.api.select(first, null); });
            for (String m : List.of("page", "whole", "export", "layout", "columns", "filter", "detail")) menu("M2_" + m, () -> call(ui.api.menus, m));
            edt(() -> { ui.showView(0); ui.treeTab.tree.selectGroup(first); }); menu("M3_tree_api", () -> call(ui.treeTab, "menu"));
            edt(() -> { JTree t = UiPreview.find(ui.treeTab.panel, JTree.class); if (t != null) t.setSelectionRow(1); }); menu("M3_tree_nhanh", () -> call(ui.treeTab, "menu"));
            edt(() -> ui.selectTab(ui.listPage.panel)); for (int i = 0; i < 60 && ui.listPage.facts() == null; i++) Thread.sleep(50);
            edt(() -> ui.listPage.table.pick(ui.listPage.facts().data.rows().get(0).id));
            for (String m : List.of("moreMenu", "actionsMenu", "groupMenu")) menu("M4_" + m, () -> call(ui.listPage, m)); menu("M4_dong", () -> ui.listPage.menu(null)); menu("M4_tongquan", () -> ui.overviewPage.menu()); menu("M4_khach", () -> ui.clientPage.menu());
            edt(() -> { ui.selectTab(ui.server.panel); ui.server.tab(ServerPage.Tab.LIST); ui.server.table.pick("s:" + ui.tracking.items().get(0).id()); });
            for (String m : List.of("groupMenu", "actionsMenu", "rowMenu")) menu("M5_" + m, () -> call(ui.server, m)); menu("M6_pageMenu", () -> call(ui.roles, "pageMenu")); menu("M6_roleMenu", () -> { ui.roles.selectRole(1); return call(ui.roles, "roleMenu"); }); edt(() -> { ui.settings.go(Setting.Part.LOG); ui.settings.log.table.pick(ui.settings.log.table.ids().get(0)); }); menu("M7_nhatky", () -> ui.settings.log.menu()); menu("M7_nhatky_trang", () -> ui.settings.log.pageMenu()); menu("M7_macdinh", () -> call(ui.settings, "usualMenu")); }
        if (first == null) return;
        List<ApiGroup> sel = g.subList(0, 3);
        dlg("D01_duyet_khach", () -> ui.exportPage.openReview("client")); dlg("D02_duyet_du_an", () -> { ui.exportPage.review.leaveNow(); ui.exportPage.openReview("project"); }); dlg("D03_duyet_hoi_dap", () -> { ui.exportPage.review.leaveNow(); ui.exportPage.openReview("qa-client"); });
        dlg("D03_them_cot", () -> ReviewParts.column(ui, null, ui.exportPage.form.desk, ui.exportPage.form.desk.spec().sheets().get(0).id(), null, null)); dlg("D03_sua_sheet", () -> ReviewParts.sheets(ui, null, ui.exportPage.form.desk));
        java.nio.file.Path khach = V1618FillFormTest.client(java.nio.file.Files.createTempDirectory("soi").resolve("Danh sach API.xlsx")); dlg("D04_dien_file_khach", () -> new FillDialog(ui).start(khach)); dlg("D05_banluu", () -> SavesDialog.open(ui)); dlg("D05_sheet_hong", () -> SavesDialog.SheetRepair.open(ui)); dlg("D06_ex_taikhoan", () -> AccountDialogs.list(ui, null)); dlg("D06_nap_file", () -> BaselineDialog.open(ui)); dlg("D06_cot_bang", () -> ListColumnsDialog.open(ui.listPage));
        dlg("D07_stt", () -> SttDialog.open(ui, SttDialog.ANEW)); dlg("D08_ex_lamchung", () -> TeamForm.open(ui)); dlg("D09_ex_placeholder", () -> PathRuleForm.open(ui, null, () -> { })); dlg("D10_ex_taikhoan_moi", () -> AccountDialogs.next(ui)); dlg("D11_ex_dongdoi", () -> TheirsForm.open(ui, null));
        dlg("D12_ex_nhom_cu", () -> ui.openOldTeam());
        dlg("D13_mo_du_an", ui::openProjectDialog); dlg("D14_du_an_moi", ui::newProject); dlg("D15_xuat_har", () -> HarForm.open(ui));
        for (int i = 1; i < 5; i++) {
            int page = i;
            dlg("D12_ex_nhom_cu_" + (i + 1), () -> ui.openOldTeam().open(page));
        }
        dlg("D20_doiten", () -> BranchForm.edit(ui, "Cửa hàng > icon \"Giỏ hàng\"", false)); dlg("D21_themnhanh", () -> BranchForm.add(ui, "Cửa hàng > icon \"Giỏ hàng\"")); dlg("D22_doiloai", () -> BranchForm.edit(ui, "Cửa hàng > icon \"Giỏ hàng\"", true)); dlg("D23_loainode", () -> KindsForm.open(ui)); dlg("D24_tag", () -> TagForm.open(ui)); dlg("D25_chonnhanh", () -> BranchPicker.open(ui, BranchPicker.move(ui, List.of(first)), x -> { })); dlg("D26_xoanhanh", () -> BranchDelete.ask(ui, "Cửa hàng > icon \"Giỏ hàng\""));
        dlg("D30_guivaitro", () -> SendForm.choose(ui, sel, "3 API", true)); dlg("D31_phamvivaitro", () -> ui.roleScopeDialog(false, RoleScopes.Scope.BRANCH, List.of("Cửa hàng > icon \"Giỏ hàng\""), null, null)); dlg("D32_soanrequest", () -> ComposerForm.open(ui.root(), e, first, null, null)); dlg("D33_nguongoc", () -> CopiesForm.open(ui, first)); dlg("D34_cungapi", () -> MarkDialogs.list(ui)); dlg("D35_doiid", () -> SwapIdForm.open(ui, g.stream().filter(x -> e.actsOn(x) != null).findFirst().orElse(first), first.results(), null));
        dlg("D40_cachguilai", () -> ResendForm.open(ui, g.stream().filter(x -> e.actsOn(x) != null).findFirst().orElse(first), List.of(), null)); dlg("D40_khoid", () -> IdsForm.open(ui, null));
        dlg("D41_luat", () -> GateRuleForm.api(ui, first, null)); dlg("D41_luatnhanh", () -> GateRuleForm.branch(ui, "Cửa hàng > icon \"Giỏ hàng\"", null)); dlg("D41_thuluat", () -> GateTryForm.open(ui)); dlg("D41_nhatky", () -> GateLogForm.open(ui));
        edt(() -> { for (String p : List.of("DELETE /api/v1/cart/items/12", "POST /api/v1/orders/77/cancel")) { String[] x = p.split(" "); e.proxyQueue().enqueue(SVC, x[0], x[1], "https://shop.example.test" + x[1], "Cửa hàng > icon \"Giỏ hàng\"", "Method ghi / xóa", "", (p + " HTTP/1.1\r\nHost: shop.example.test\r\n\r\n").getBytes()); } }); Thread.sleep(600);
        page("09a_dangchan", () -> { tab("Thu thập"); ui.showView(0); ui.tick(true); }); dlg("D42_hangcho", () -> ui.queue.show());
        edt(() -> ui.roles.selectRole(1)); dlg("D50_token", () -> RoleDialogs.take(ui, ui.roles, ui.roles.form.shown())); dlg("D51_ping", () -> RoleCheck.open(ui, ui.roles, null)); dlg("D52_sosanh", () -> RoleDialogs.compare(ui, null)); dlg("D53_dan", () -> RoleDialogs.paste(ui, ui.roles, ui.roles.form.shown())); dlg("D54_themvaitro", () -> RoleDialogs.add(ui, ui.roles));
        dlg("D60_server_noi", () -> TrackingDialog.open(ui, ui.tracking)); dlg("D61_kieuten", () -> ServerEditor.manageStyles(ui)); dlg("D62_server_ten", () -> ServerEditor.nameMany(ui, ui.tracking.items())); dlg("D62_server_ghi", () -> ServerEditor.ask(ui, "Ghi lên server", "Sửa tên", ui.tracking.place(), ui.tracking.items().stream().map(i -> themythofcrawl.server.WriteLog.Want.of(i, Map.of("name", "Home > Giỏ hàng"))).toList(), "")); dlg("D62_server_thongke", () -> new ServerDialogs.Stats(ui, ui.tracking.items(), null, (a, b) -> { }).frame.show()); dlg("D63_tuday", () -> AutoPushDialog.open(ui)); dlg("D64_logger_xuat", () -> LoggerExportDialog.open(ui, LoggerExportDialog.fromGroups(g))); dlg("D66_bancon", () -> CarryDialogs.makeChild(ui)); dlg("D66_xuat_ws", () -> CarryDialogs.export(ui)); dlg("D66_cac_bancon", () -> CarryDialogs.children(ui)); dlg("D66_gop", () -> CarryDialogs.mergeOther(ui));
        dlg("D71_baoloi", () -> IssueForm.open(ui, ui.root(), "Thu thập")); dlg("D73_duanmoi", () -> call(ui, "newProject"));
    }
}
