package themythofcrawl.ui;

import java.awt.Component;
import java.util.List;

import javax.swing.JPopupMenu;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.GroupCluster;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.place.PlacementBook;

/** Right-click menu of a branch tree (the API tab's, the Cây tab's and the pop-out window's). */
final class TreeMenus {
    private TreeMenus() {
    }

    static void show(MainPanel ui, BranchTree tree, Component c, int x, int y) {
        Engine engine = ui.engine;
        Node n = tree.selectedNode();
        if (n == null) {
            return;
        }
        List<ApiGroup> many = tree.selectedGroups();
        JPopupMenu m = new JPopupMenu();
        switch (n.kind) {
            case ROOT, FOLDER -> {
                String prefix = n.kind == Node.Kind.FOLDER ? (String) n.payload : "";
                String title = prefix.isEmpty() ? "Tất cả" : prefix;
                if (n.kind == Node.Kind.FOLDER) {
                    boolean isFocusedHere = tree.focusPath() != null && Hierarchy.same(tree.focusPath(), prefix);
                    if (isFocusedHere) {
                        m.add(Ui.item("Thoát chế độ Tập trung (Hiện lại toàn bộ cây)", Icons::focus,
                                () -> {
                                    if (tree == ui.api.tree) {
                                        ui.api.clearFocusBranch();
                                    } else {
                                        ui.treeTab.clearFocusBranch();
                                    }
                                }));
                    } else {
                        m.add(Ui.item("Tập trung vào nhánh \"" + Hierarchy.leaf(prefix) + "\" (Kèm nhánh con)", Icons::focus,
                                () -> {
                                    if (tree == ui.api.tree) {
                                        ui.api.setFocusBranch(prefix, true);
                                    } else {
                                        ui.treeTab.setFocusBranch(prefix, true);
                                    }
                                }));
                    }
                    m.add(Ui.item("Đặt \"" + title + "\" làm đích cho request mới", Icons::arrowRight,
                            () -> ui.setDestination(prefix)));
                    m.add(Ui.item("Thêm mục con (Folder / Link / Button / Icon...)...", Icons::plus,
                            () -> ui.addSubfolder(prefix)));
                    m.add(Ui.item("Đổi loại & Icon nhánh \"" + Hierarchy.leaf(prefix) + "\"...", Icons::sliders,
                            () -> ui.editNodeTypeDialog(prefix)));
                    m.addSeparator();
                } else {
                    if (tree.focusPath() != null) {
                        m.add(Ui.item("Thoát chế độ Tập trung (Hiện lại toàn bộ cây)", Icons::focus,
                                () -> {
                                    if (tree == ui.api.tree) {
                                        ui.api.clearFocusBranch();
                                    } else {
                                        ui.treeTab.clearFocusBranch();
                                    }
                                }));
                        m.addSeparator();
                    }
                    m.add(Ui.item("Thêm mục con (Folder / Link / Button / Icon...)...", Icons::plus,
                            () -> ui.addSubfolder(null)));
                }
                m.add(Ui.item("Gửi cả nhánh \"" + title + "\"", t -> Icons.send(t.critical.text()), () -> {
                    List<themythofcrawl.core.ProxyInterceptQueue.PendingRequest> held = tree.selectedHeld();
                    int forwarded = 0;
                    for (var pr : held) {
                        Engine.HeldRelease r = engine.releaseHeld(pr,
                                themythofcrawl.core.ProxyInterceptQueue.ResolutionKind.FORWARD, pr.originalRequest());
                        if (r == Engine.HeldRelease.RELEASED || r == Engine.HeldRelease.SENT_LATE) {
                            forwarded++;
                        }
                    }
                    if (!many.isEmpty()) {
                        ui.send(many);
                    }
                    if (forwarded > 0) {
                        ui.syncHeader();
                        ui.flash("Đã gửi lên Server " + forwarded + " request chờ duyệt"
                                + (!many.isEmpty() ? " + " + many.size() + " API" : "") + ".");
                    }
                }));
                if (n.kind == Node.Kind.FOLDER) {
                    m.addSeparator();
                    ui.placeItems(m, many);
                    m.addSeparator();
                    m.add(Ui.item("Đổi tên Nhánh \"" + title + "\" (Cập nhật cả cấp con)...", Icons::edit,
                            () -> ui.renameBranchDialog(prefix)));
                    m.add(branchColorMenu(ui, engine, prefix, title));
                    m.add(Ui.item("Đẩy Nhánh \"" + title + "\" sang Burp Repeater", Icons::repeater, () -> ui.push(many)));
                    m.add(Ui.item("Đẩy / Gửi Nhánh \"" + title + "\" có chọn vai trò...", Icons::target,
                            () -> ui.pushDialog(false, many, "Nhánh \"" + title + "\"")));
                    m.add(Ui.item("Copy path nhánh \"" + title + "\"", t -> Icons.copy(t.muted), () -> {
                        Ui.copyToClipboard(prefix);
                        ui.flash("Đã copy path nhánh: " + prefix);
                    }));
                    m.add(Ui.item("Copy STT + Path của các API trong nhánh", t -> Icons.copy(t.muted), () -> ui.copy(many)));
                    m.add(Ui.item("Bật / Tắt vai trò cho nhánh \"" + title + "\"...", Icons::sliders,
                            () -> ui.roleScopeDialog(false, RoleScopes.Scope.BRANCH, List.of(prefix), null, null)));
                    boolean branchWait = engine.actionEngine().isBranchInterceptWait(prefix)
                            && engine.actionEngine().isInterceptWaitEnabled();
                    m.add(Ui.item(branchWait
                                    ? "Tắt Chặn chờ duyệt (Đợi tôi bấm Gửi) cho nhánh \"" + Hierarchy.leaf(prefix) + "\""
                                    : "Bật Chặn chờ duyệt (Đợi tôi bấm Gửi) cho nhánh \"" + Hierarchy.leaf(prefix) + "\"",
                            t -> Icons.strategyShield(branchWait ? t.danger.text() : t.accent.text(), 14),
                            () -> {
                                boolean next = !branchWait;
                                engine.toggleBranchInterceptWait(prefix, next);
                                ui.syncHeader();
                                ui.flash(next
                                        ? "Đã bật Chặn chờ duyệt cho nhánh \"" + prefix + "\" — request khớp sẽ hiện ngay trên Cây ở trạng thái [Chờ duyệt]!"
                                        : "Đã tắt Chặn chờ duyệt cho nhánh \"" + prefix + "\"");
                            }));
                    m.add(Ui.item("Luật cho nhánh \"" + Hierarchy.leaf(prefix) + "\"...", Icons::strategyShield,
                            () -> ActionWorkbenchDialog.showForBranch(c, engine, prefix, () -> ui.tick(true))));
                    m.addSeparator();
                    m.add(Ui.item("Xóa Nhánh \"" + title + "\"...", t -> Icons.trash(t.danger.text()),
                            () -> ui.deleteBranchDialog(prefix)));
                }
            }
            case HELD_PENDING -> {
                var pr = BranchTree.heldOf(n);
                if (pr != null) {
                    m.add(Ui.item(engine.classifyHeld(pr), false, () -> { }));
                    m.addSeparator();
                    m.add(Ui.item("Gửi riêng (không qua Logger++)", t -> Icons.send(t.info.text(), 13), () -> {
                        var kind = themythofcrawl.core.ProxyInterceptQueue.ResolutionKind.FORWARD_QUIET;
                        Engine.HeldRelease r = engine.releaseHeld(pr, kind, pr.originalRequest());
                        ui.syncHeader();
                        ui.flash(r == Engine.HeldRelease.RELEASED ? "Đã gửi riêng: " + pr.method() + " " + Text.shortPath(pr.path(), 40) : Engine.releaseNote(r, kind, pr));
                    }));
                    int heldAll = engine.proxyQueue().pendingCount();
                    List<themythofcrawl.core.ProxyInterceptQueue.PendingRequest> heldSel = tree.selectedHeld();
                    if (heldSel.size() > 1) {
                        m.add(Ui.item("Gửi " + heldSel.size() + " request đang chọn", t -> Icons.sendAll(t.accent.text()),
                                () -> ui.forwardHeld(heldSel, false)));
                        m.add(Ui.item("Gửi riêng " + heldSel.size() + " request đang chọn", t -> Icons.sendAll(t.info.text()),
                                () -> ui.forwardHeld(heldSel, true)));
                    }
                    if (heldAll > 1) {
                        m.add(Ui.item("Gửi tất cả " + heldAll + " request đang chờ", t -> Icons.sendAll(t.accent.text()),
                                () -> ui.forwardHeld(engine.proxyQueue().pending(), false)));
                        m.add(Ui.item("Gửi riêng tất cả " + heldAll + " request đang chờ", t -> Icons.sendAll(t.info.text()),
                                () -> ui.forwardHeld(engine.proxyQueue().pending(), true)));
                    }
                    m.addSeparator();
                    m.add(Ui.item("Gửi lên server ngay", t -> Icons.send(t.accent.text(), 13), () -> {
                        var kind = themythofcrawl.core.ProxyInterceptQueue.ResolutionKind.FORWARD;
                        Engine.HeldRelease r = engine.releaseHeld(pr, kind, pr.originalRequest());
                        ui.syncHeader();
                        ui.flash(r == Engine.HeldRelease.RELEASED ? "Đã gửi lên Server: " + pr.method() + " " + Text.shortPath(pr.path(), 40) : Engine.releaseNote(r, kind, pr));
                    }));
                    m.add(Ui.item("Lưu nháp vào Cây & Giữ (Không đẩy Server)", t -> Icons.strategyShield(t.warning.text(), 13), () -> {
                        var kind = themythofcrawl.core.ProxyInterceptQueue.ResolutionKind.HOLD_AND_SPOOF;
                        Engine.HeldRelease r = engine.releaseHeld(pr, kind, pr.originalRequest());
                        ui.syncHeader();
                        ui.flash(r == Engine.HeldRelease.RELEASED ? "Đã lưu nháp vào Cây (không gửi lên Server): " + pr.method() + " " + Text.shortPath(pr.path(), 40) : Engine.releaseNote(r, kind, pr));
                    }));
                    m.add(Ui.item("Hủy bỏ (Drop — không gửi)", t -> Icons.stop(t.danger.text(), 13), () -> {
                        var kind = themythofcrawl.core.ProxyInterceptQueue.ResolutionKind.DROP;
                        Engine.HeldRelease r = engine.releaseHeld(pr, kind, null);
                        ui.syncHeader();
                        ui.flash(r == Engine.HeldRelease.RELEASED ? "Đã hủy bỏ (Drop): " + pr.method() + " " + Text.shortPath(pr.path(), 40) : Engine.releaseNote(r, kind, pr));
                    }));
                    m.addSeparator();
                    m.add(Ui.item("+ Cho API này đi thẳng & Gửi", t -> Icons.check(t.success.text(), 13), () -> {
                        String host = pr.service() != null ? pr.service().host() : "";
                        engine.actionEngine().policyLedger().createAtTop(
                                themythofcrawl.model.ActionPolicy.quickAllowPath(host, pr.path(), List.of(pr.method()), "Cây chính"));
                        engine.saveActionPolicies();
                        var kind = themythofcrawl.core.ProxyInterceptQueue.ResolutionKind.FORWARD;
                        Engine.HeldRelease r = engine.releaseHeld(pr, kind, pr.originalRequest());
                        ui.syncHeader();
                        ui.flash(r == Engine.HeldRelease.RELEASED ? "Đã thêm ngoại lệ ALLOW & gửi lên Server!" : Engine.releaseNote(r, kind, pr));
                    }));
                    m.add(Ui.item("Mở Hàng chờ Chặn chi tiết...", Icons::strategyShield,
                            () -> ProxyInterceptDialog.showFloating(ui)));
                }
            }
            case APIS -> {
                String branch = (String) n.payload;
                String title = Hierarchy.leaf(branch);
                m.add(Ui.item("Gửi " + many.size() + " API trực tiếp của \"" + title + "\"", t -> Icons.send(t.critical.text()),
                        () -> ui.send(many)));
                m.add(Ui.item("Đẩy " + many.size() + " API sang Burp Repeater", Icons::repeater, () -> ui.push(many)));
                m.add(Ui.item("Đẩy / Gửi có chọn vai trò...", Icons::target,
                        () -> ui.pushDialog(false, many, "API của nhánh \"" + title + "\"")));
                m.add(Ui.item("Copy STT + Path của " + many.size() + " API", t -> Icons.copy(t.muted), () -> ui.copy(many)));
                m.add(Ui.item("Bật / Tắt vai trò cho các API này...", Icons::sliders,
                        () -> ui.roleScopeDialog(false, RoleScopes.Scope.API, null, many, null)));
                m.addSeparator();
                m.add(ui.clusterMenu(many));
                m.add(ui.tagMenu(many));
                m.addSeparator();
                ui.placeItems(m, many);
                m.addSeparator();
                m.add(Ui.item("Thêm mục con vào \"" + title + "\"...", Icons::plus, () -> ui.addSubfolder(branch)));
            }
            case CLUSTER -> {
                GroupCluster cl = (GroupCluster) n.payload;
                m.add(Ui.item(cl.collapsed() ? "Mở rộng Nhóm [" + cl.name() + "]" : "Thu gọn Nhóm [" + cl.name() + "]",
                        Icons::cluster, () -> {
                            engine.toggleClusterCollapsed(cl.id());
                            ui.tick(true);
                        }));
                m.add(Ui.item("Đổi tên Nhóm...", Icons::edit, () -> ui.editClusterDialog(cl)));
                m.add(Ui.item("Gỡ Nhóm (giữ nguyên toàn bộ API trong nhánh)", Icons::undo, () -> {
                    engine.dissolveCluster(cl.id());
                    ui.tick(true);
                    ui.flash("Đã gỡ Nhóm [" + cl.name() + "] — các API giữ nguyên vị trí");
                }));
                m.addSeparator();
                m.add(Ui.item("Gửi tất cả " + many.size() + " API trong Nhóm", t -> Icons.send(t.critical.text()),
                        () -> ui.send(many)));
                m.add(Ui.item("Đẩy Nhóm sang Burp Repeater", Icons::repeater, () -> ui.push(many)));
                m.add(Ui.item("Copy STT + Path của Nhóm (" + many.size() + " API)", t -> Icons.copy(t.muted),
                        () -> ui.copy(many)));
                m.add(ui.tagMenu(many));
            }
            case GROUP, ORIG, ROLE -> {
                ApiGroup g = BranchTree.groupOf(n);
                themythofcrawl.model.RoleResult nodeRole = n.kind == Node.Kind.ROLE && n.payload instanceof themythofcrawl.model.RoleResult rr ? rr : null;
                List<ApiGroup> targetGs = many.isEmpty() ? List.of(g) : many;
                m.add(Ui.item(g.results().isEmpty() ? "Gửi API #" + g.gid() + " (tài khoản crawl)"
                        : "Gửi API #" + g.gid() + " (" + g.results().size() + " vai trò)", t -> Icons.send(t.critical.text()),
                        () -> ui.send(targetGs)));
                m.add(SendMenus.build(ui, targetGs, nodeRole));
                if (n.kind == Node.Kind.ORIG || n.kind == Node.Kind.GROUP) {
                    m.add(Ui.item("Sửa request gốc (tài khoản crawl)...", t -> Icons.edit(t.info.text()),
                            () -> RequestComposerDialog.showFloating(c, engine, g, g.origResult(), () -> ui.tick(true))));
                    m.add(Ui.item("Khôi phục request lúc bắt", Icons::undo, g.originalEdited(), () -> {
                        if (ui.confirmDialog("Khôi phục request lúc bắt cho " + Text.apiLabel(g.gid())
                                + "?\nBản đã sửa của tài khoản crawl sẽ bị thay bằng bản lúc bắt.")) {
                            engine.restoreCapturedRequest(g);
                            ui.tick(true);
                            ui.flash("Đã khôi phục request lúc bắt của " + Text.apiLabel(g.gid()) + ".");
                        }
                    }));
                }
                m.add(Ui.item("Sửa & gửi...", t -> Icons.edit(t.info.text()),
                        () -> RequestComposerDialog.showFloating(c, engine, g, nodeRole, () -> ui.tick(true))));
                m.add(ActionMenus.buildForApi(c, engine, g, nodeRole != null ? List.of(nodeRole) : null, () -> ui.tick(true)));
                m.add(Ui.item("Hỏi đáp (Q&A / Info)..." + (g.qa().isEmpty() ? "" : "   (đang có " + g.qa().size() + ")"),
                        t -> Icons.info(t.info.text()), () -> QaDialog.open(ui, g, null)));
                m.add(Ui.item(targetGs.size() > 1 ? "Cùng 1 API (" + targetGs.size() + " path khác nhau ở ID)..." : "Cùng 1 API: đoạn path này là ID...",
                        Icons::dup, () -> PathPatternDialog.open(ui, targetGs)));
                m.add(Ui.item("Vì sao là API mới / trùng?", t -> Icons.info(t.info.text()), () -> PathPatternDialog.why(ui, g)));
                if (g.target() != null) {
                    themythofcrawl.excel.TargetEntry tg = g.target();
                    javax.swing.JMenu xm = new javax.swing.JMenu("Excel dòng " + tg.rowNo() + " (STT " + tg.sttText() + ")");
                    xm.add(Ui.item("Mở file Excel tại dòng " + tg.rowNo(), Icons::excel, () -> ExcelJump.open(ui, tg)));
                    xm.add(Ui.item("Xem dòng trong tab Excel", Icons::excel, () -> ui.jumpToTarget(tg)));
                    xm.add(Ui.item("Chép vị trí (" + ExcelJump.where(ui.engine.targets(), tg) + ")", Icons::dup,
                            () -> Ui.copyToClipboard(ExcelJump.where(ui.engine.targets(), tg))));
                    m.add(xm);
                }
                m.add(Ui.item("Đánh dấu lỗi..." + (g.openBugCount() > 0 ? "   (đang có " + g.openBugCount() + ")" : ""),
                        t -> Icons.alertMark(t.danger.text(), 13), () -> BugsTab.BugMarkDialog.mark(ui, g, null,
                                nodeRole != null && !nodeRole.original() ? nodeRole.roleKey() : "", "")));
                m.add(Ui.item("Đẩy API #" + g.gid() + " sang Burp Repeater (Gọn)", Icons::repeater, () -> ui.push(g)));
                m.add(Ui.item("Đẩy lên server bản đã lưu" + (targetGs.size() > 1 ? " (" + targetGs.size() + " API)" : "") + "...",
                        t -> Icons.upload(t.fg, 13), () -> LoggerExportDialog.openGroups(ui, targetGs)));
                long kept = targetGs.stream().filter(ApiGroup::recoverableOk).count();
                if (kept > 0) {
                    m.add(Ui.item("Lấy lại bản 200" + (kept > 1 ? " (" + kept + " API)" : "") + ", không gửi gì", Icons::undo,
                            () -> ui.restoreOk(targetGs)));
                }
                javax.swing.JMenu old = targetGs.size() == 1 ? ui.versionsMenu(targetGs.get(0)) : null;
                if (old != null) {
                    m.add(old);
                }
                String label = engine.copyLabel(g, false);
                m.add(Ui.item("Copy STT + Path   (" + (label.length() > 60 ? label.substring(0, 60) : label) + ")",
                        t -> Icons.copy(t.muted), () -> ui.copy(targetGs)));
                m.add(Ui.item("Đẩy / Gửi API #" + g.gid() + " có chọn vai trò...", Icons::target,
                        () -> ui.pushDialog(false, List.of(g), Text.apiLabel(g.gid()))));
                m.add(Ui.item("Bật / Tắt vai trò cho API #" + g.gid() + "...", Icons::sliders,
                        () -> ui.roleScopeDialog(false, RoleScopes.Scope.API, null, targetGs, null)));
                boolean dup = targetGs.size() == 1 && !engine.isOrigin(g);
                m.add(Ui.item(targetGs.size() > 1 ? "Xóa " + targetGs.size() + " API..." : dup ? "Xóa lần bắt trùng này"
                                : "Xóa API (bản gốc)...", t -> Icons.trash(t.danger.text()), () -> ui.delete(targetGs)));
                m.addSeparator();
                m.add(ui.clusterMenu(targetGs));
                m.add(ui.tagMenu(targetGs));
                m.add(Ui.item("Các lần bắt...", Icons::dup, () -> ui.openLineage(g, c, x, y)));
                m.addSeparator();
                ui.placeItems(m, targetGs);
            }
            case PLACE -> {
                Object[] p = (Object[]) n.payload;
                ApiGroup g = (ApiGroup) p[0];
                String place = (String) p[1];
                if ("old".equals(p[2])) {
                    m.add(Ui.item("Giữ API #" + g.gid() + " ở vị trí cũ: " + place,
                            t -> Icons.check(t.success.text()), () -> engine.confirm(List.of(g), "giữ ở vị trí cũ")));
                } else {
                    m.add(Ui.item("Chuyển API #" + g.gid() + " sang nơi vừa gặp: " + place, Icons::move,
                            () -> engine.moveToPath(List.of(g), place, "chọn nơi vừa gặp")));
                }
                m.add(Ui.item("Chuyển sang đường dẫn khác...", Icons::move, () -> ui.moveDialog(List.of(g))));
                m.add(Ui.item("Các lần bắt...", Icons::dup, () -> ui.openLineage(g, c, x, y)));
                m.add(Ui.item("Lịch sử vị trí của API này", Icons::compass, () -> ui.showPlaceOf(g.bookKey())));
            }
            case GHOSTS -> m.add(Ui.item("Xem API đã xóa trong Cần xử lý > Giữ chỗ", Icons::compass, () -> {
                ui.showPlaceOf(null);
                ui.audit.placeView(2);
            }));
            case GHOST -> {
                PlacementBook.Record r = (PlacementBook.Record) n.payload;
                m.add(Ui.item("Sửa vị trí giữ chỗ (" + (r.place == null ? "-" : r.place) + ")...", Icons::edit,
                        () -> ui.audit.editPlace(r)));
                m.add(Ui.item("Cho phép bắt lại ngay (xóa khóa chống trùng)", Icons::refresh,
                        () -> ui.flash("Đã xóa " + engine.allowRecapture(r.key) + " khóa chống trùng")));
                m.add(Ui.item("Quên giữ chỗ (lần sau bắt lại sẽ vào đích hiện tại)", Icons::error, () -> engine.forgetPlace(r.key)));
                m.add(Ui.item("Lịch sử trong tab Audit", Icons::compass, () -> ui.showPlaceOf(r.key)));
            }
            case MISSINGS, MISSING -> {
                m.add(Ui.item("Xem trong Excel > Dự án (lọc: còn thiếu của tôi)", Icons::excel, () -> {
                    ui.selectTab(ui.excel.panel);
                    ui.excel.showProject();
                }));
                if (n.kind == Node.Kind.MISSING && n.payload instanceof themythofcrawl.project.ProjectData.Row sr && sr.fromServer()) {
                    m.add(Ui.item("Chép URL / path", t -> Icons.copy(t.muted), () -> Ui.copyToClipboard(sr.path)));
                    m.add(Ui.item("Mở tab Server", Icons::upload, () -> ui.selectTab(ui.server.panel)));
                }
                if (n.kind == Node.Kind.MISSING && n.payload instanceof themythofcrawl.project.ProjectData.Row r && !r.fromServer()) {
                    String me = ui.project.myLetter();
                    m.add(Ui.item("Đặt OOS cho tài khoản " + me + " (ngoài phạm vi)", Icons::hide,
                            () -> ui.project.mark(r.id, me, themythofcrawl.project.AccStatus.OOS, "")));
                    m.add(Ui.item("Đặt Denied cho tài khoản " + me + " (đã thử tay, bị chặn)", Icons::stop,
                            () -> ui.project.mark(r.id, me, themythofcrawl.project.AccStatus.DENIED, "")));
                    m.add(Ui.item("Copy path", t -> Icons.copy(t.muted), () -> Ui.copyToClipboard(r.path)));
                }
                m.add(Ui.item("Tắt dòng này (Cây > ... > Hiện API tài khoản trên chưa gọi)", Icons::hide, () -> {
                    ui.project.setShowMissing(false);
                    ui.treeTab.refreshIfVisible();
                }));
            }
            default -> {
                return;
            }
        }
        m.show(c, x, y);
    }

    /** V_12.8 "Màu nhánh": pick one colour for a branch and everything inside it. */
    static javax.swing.JMenu branchColorMenu(MainPanel ui, Engine engine, String prefix, String title) {
        javax.swing.JMenu cm = new javax.swing.JMenu("Màu nhánh \"" + title + "\"");
        cm.setIcon(Icons.palette(themythofcrawl.ui.theme.Theme.current()));
        String cur = engine.explicitBranchColor(prefix);
        cm.add(Ui.item((cur == null ? "[đang dùng] " : "") + "Tự động (" + themythofcrawl.core.BranchColors.Source
                .of(engine.config().treeColorSource).label.toLowerCase(java.util.Locale.ROOT) + ")", () -> {
                    engine.setBranchColor(prefix, null);
                    ui.tick(true);
                }));
        cm.addSeparator();
        for (int i = 0; i < themythofcrawl.core.BranchColors.PALETTE.size(); i++) {
            String key = themythofcrawl.core.BranchColors.PALETTE.get(i);
            String name = themythofcrawl.core.BranchColors.PALETTE_NAMES.get(i);
            cm.add(Ui.item((key.equals(cur) ? "[đang dùng] " : "") + name,
                    t -> Icons.palette(BranchColorPainter.token(t, key, 1).base(), 14), () -> {
                        engine.setBranchColor(prefix, key);
                        ui.tick(true);
                        ui.flash("Nhánh \"" + title + "\": màu " + name);
                    }));
        }
        cm.addSeparator();
        cm.add(Ui.item((themythofcrawl.core.BranchColors.NONE.equals(cur) ? "[đang dùng] " : "") + "Không tô nhánh này", () -> {
            engine.setBranchColor(prefix, themythofcrawl.core.BranchColors.NONE);
            ui.tick(true);
        }));
        return cm;
    }
}
