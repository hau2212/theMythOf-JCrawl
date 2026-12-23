package themythofcrawl.ui;

import java.util.*;
import java.util.List;
import javax.swing.*;
import themythofcrawl.model.*;

class AuditList extends Audit {
    static JTabbedPane sub(JComponent c, int depth) { List<JTabbedPane> l = new ArrayList<>(); all(c, JTabbedPane.class, l); return l.get(Math.min(depth, l.size() - 1)); }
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
        page("03a_tonghop", () -> tab("Tổng hợp"));
        for (int i = 0; i < 4; i++) { int k = i; page("03b_canxuly_" + i, () -> { tab("Cần xử lý"); ui.audit.show(k, null); }); }
        page("03c_loi", () -> tab("Lỗi"));
        page("04a_excel_tongquan", () -> { tab("Excel"); ui.excel.showOverview(); });
        page("04b_excel_danhsach_duan", () -> { tab("Excel"); ui.excel.showProject(); ui.excel.projectTab.reload(); }); 
        page("04b2_excel_danhsach_duan", () -> { tab("Excel"); ui.excel.showProject(); ui.excel.projectTab.reload(); });
        page("04c_excel_danhsach_chuan", () -> { tab("Excel"); ui.excel.showStandard(); });
        page("04d_excel_hoidap", () -> { tab("Excel"); ui.excel.showQa(); });
        page("04e_excel_khachhang", () -> { tab("Excel"); ui.excel.showClient(); });
        page("04f_excel_baocao", () -> { tab("Excel"); sub(ui.excel.panel, 0).setSelectedIndex(3); });
        for (int i = 0; i < 6; i++) { int k = i; page("05_server_" + i, () -> { tab("Server"); ui.server.showSub(k); }); }
        page("06a_daylen", () -> tab("Đẩy lên server"));
        if (!g.isEmpty()) page("06b_danhsachday", () -> { ui.addToPushList(LoggerExportDialog.fromGroups(g.subList(0, 6))); ui.openPushList(); });
        page("07a_caidat", () -> { tab("Cài đặt"); });
        page("07b_caidat_nangcao", () -> { tab("Cài đặt"); ui.settings.setAdvancedShown(true); });
        page("07c_hoatdong", () -> { tab("Cài đặt"); sub((JComponent) ui.tabs.getSelectedComponent(), 0).setSelectedIndex(1); });
        page("08a_timnhanh", () -> { tab("Thu thập"); ui.showView(0); ui.spotlight.open(); ui.spotlight.searchField().setText("xuất"); });
        // menus
        for (String m : List.of("destinationMenu", "todoMenu", "optionsMenu", "statusMenu", "workspaceMenu", "compactControlsMenu")) menu("M1_" + m, () -> { tab("Thu thập"); return call(ui, m); });
        if (first != null) { edt(() -> { tab("Thu thập"); ui.showView(2); ui.api.select(first, null); });
            for (String m : List.of("layoutMenu", "buildCompactToolbarMenu", "buildCompactInspectorMenu", "filterPopupMenu", "groupMenu", "resultMenu", "sendMenu", "repeaterMenu", "toolsMenu", "branchMenu")) menu("M2_" + m, () -> call(ui.api, m));
            edt(() -> { ui.showView(0); ui.treeTab.tree.selectGroup(first); }); menu("M3_tree_api", () -> call(ui.treeTab, "menu"));
            edt(() -> { JTree t = UiPreview.find(ui.treeTab.panel, JTree.class); if (t != null) t.setSelectionRow(1); }); menu("M3_tree_nhanh", () -> call(ui.treeTab, "menu"));
            menu("M4_accountMenu", () -> call(ui.excel.projectTab, "accountMenu")); menu("M4_reportMenu", () -> call(ui.excel.projectTab, "reportMenu")); menu("M4_excelMenu", () -> call(ui.excel, "excelMenu")); menu("M5_listMenu", () -> call(ui.server, "listMenu")); menu("M6_ruleEditorMenu", () -> call(ui.roles, "ruleEditorMenu")); menu("M6_roleMenu", () -> call(ui.roles, "roleMenu", true)); menu("M7_logMenu", () -> call(ui.log, "logMenu")); }
        if (first == null) return;
        List<ApiGroup> sel = g.subList(0, 3);
        dlg("D01_ex_cot", () -> ProjectDialogs.columns(ui, null)); dlg("D02_ex_sheet", () -> ProjectDialogs.sheets(ui)); dlg("D03_ex_xuat", () -> ProjectDialogs.export(ui)); dlg("D04_ex_guikhach", () -> ProjectDialogs.sendClient(ui)); dlg("D05_ex_saoluu", () -> ProjectDialogs.backups(ui)); dlg("D06_ex_taikhoan", () -> ProjectDialogs.accounts(ui));
        dlg("D07_ex_hoidap_sua", () -> QaDialog.open(ui, first, first.qa().get(0))); dlg("D07_ex_hoidap_moi", () -> QaDialog.open(ui, pay, null)); dlg("D08_ex_lamchung", () -> TeamWizard.open(ui)); dlg("D09_ex_placeholder", () -> themythofcrawl.ui.ExcelPlaceholderDialog.show(ui.root(), e, null, () -> { })); dlg("D10_ex_taikhoan_moi", () -> ui.excel.familyTab.createChild()); dlg("D11_ex_dongdoi", () -> TeammateDialog.open(ui, null));
        dlg("D12_ex_nhom_cu", () -> TeamCollabDialog.show(ui.root(), e, 0, () -> { }));
        dlg("D20_doiten", () -> RenameBranchDialog.ask(ui, "Cửa hàng > icon \"Giỏ hàng\"")); dlg("D21_themnhanh", () -> NodeEditorDialog.showAdd(ui.root(), e, "Cửa hàng > icon \"Giỏ hàng\"", false, true)); dlg("D22_doiloai", () -> NodeEditorDialog.showEditType(ui.root(), e, "Cửa hàng > icon \"Giỏ hàng\"")); dlg("D23_loainode", () -> NodeTypeManagerDialog.show(ui.root(), e)); dlg("D24_tag", () -> TagManagerDialog.show(ui)); dlg("D25_chonnhanh", () -> PathPicker.pick(ui.root(), "Chuyển 1 API sang đường dẫn khác", e.branches().stream().map(b -> b.name()).toList(), "Cửa hàng", "Chọn nhánh đích")); dlg("D26_cap", () -> LevelsDialog.show(ui.root(), e));
        dlg("D30_guivaitro", () -> PushDialog.show(ui.root(), sel, "3 API", null, true)); dlg("D31_phamvivaitro", () -> ui.roleScopeDialog(false, RoleScopes.Scope.BRANCH, List.of("Cửa hàng > icon \"Giỏ hàng\""), null, null)); dlg("D32_soanrequest", () -> RequestComposerDialog.open(ui.root(), e, first, null, ui)); dlg("D33_nguongoc", () -> LineageDialog.show(ui, first)); dlg("D34_cungapi", () -> PathPatternDialog.open(ui, sel)); dlg("D35_doiid", () -> ActionMenus.showManualIdReplaceDialog(ui.root(), e, first, List.of("15"), List.of("16", "17"), first.results(), () -> { }));
        dlg("D40_baoveduleu", () -> ActionWorkbenchDialog.show(ui.root(), e, first, first.results(), 0, () -> { })); dlg("D41_thietlapchan", () -> ProxyGateDialog.show(ui));
        edt(() -> { for (String p : List.of("DELETE /api/v1/cart/items/12", "POST /api/v1/orders/77/cancel")) { String[] x = p.split(" "); e.proxyQueue().enqueue(SVC, x[0], x[1], "https://shop.example.test" + x[1], "Cửa hàng > icon \"Giỏ hàng\"", "Method ghi / xóa", "", (p + " HTTP/1.1\r\nHost: shop.example.test\r\n\r\n").getBytes()); } }); Thread.sleep(600);
        page("09a_dangchan", () -> { tab("Thu thập"); ui.showView(0); ui.tick(true); }); dlg("D42_hangcho", () -> ProxyInterceptDialog.showFloating(ui));
        dlg("D50_token", () -> call(ui.roles, "extractTokenDialog")); dlg("D51_ping", () -> call(ui.roles, "pingRolesDialog")); dlg("D52_sosanh", () -> call(ui.roles, "compareRolesDialog")); dlg("D53_jwt", () -> call(ui.roles, "setJwt"));
        dlg("D60_server_noi", () -> TrackingDialog.open(ui, ui.tracking)); dlg("D61_kieuten", () -> ServerEditor.manageStyles(ui)); dlg("D62_server_sua", () -> ServerEditor.editField(ui, ui.tracking.items().get(0), "name")); dlg("D63_tuday", () -> AutoPushDialog.open(ui)); dlg("D64_logger_xuat", () -> LoggerExportDialog.open(ui, LoggerExportDialog.fromGroups(g))); dlg("D65_logger_day", () -> LoggerPushDialog.show(ui, sel));
        dlg("D70_tukiemtra", () -> SelfCheckDialog.open(ui)); dlg("D71_baoloi", () -> ReportIssueDialog.open(ui.root(), "Thu thập")); dlg("D72_nhatky", () -> ClaudeLogDialog.show(ui.root(), e)); dlg("D73_duanmoi", () -> call(ui, "newProject"));
        menu("M8_trung", () -> { tab("Thu thập"); ui.showView(2); return DupPopup.show(ui, first, ui.api.table, 200, 60); });
    }
}
