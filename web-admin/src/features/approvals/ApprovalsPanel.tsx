'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { Check, Eye, Image as ImageIcon, RefreshCw, X } from 'lucide-react';
import { HrRequestDto, webAdminApi } from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';
import { formatRequestStatusLabel, formatRequestTypeLabel } from '../../shared/utils/uxCopy';

interface ApprovalsPanelProps {
  token: string;
  userRole: string;
  selectedBranchId?: string;
}

export function ApprovalsPanel({
  token,
  userRole,
  selectedBranchId = 'ALL',
}: ApprovalsPanelProps) {
  const [items, setItems] = useState<HrRequestDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [filterType, setFilterType] = useState<string>('ALL');
  const [busyId, setBusyId] = useState<string | null>(null);
  const [selectedItem, setSelectedItem] = useState<HrRequestDto | null>(null);
  const [decisionNote, setDecisionNote] = useState('');

  const canApprove = ['MANAGER', 'OWNER', 'ADMIN', 'HR'].includes(userRole.toUpperCase());

  const loadPending = useCallback(
    async (signal?: AbortSignal) => {
      if (!canApprove) {
        setLoading(false);
        return;
      }
      setLoading(true);
      setError(null);
      try {
        const data = await webAdminApi.getPendingApprovals(token, selectedBranchId, signal);
        setItems(data);
      } catch (err) {
        if ((err as Error).name !== 'AbortError') {
          setError(err instanceof Error ? err.message : 'Không thể tải danh sách chờ duyệt.');
        }
      } finally {
        setLoading(false);
      }
    },
    [token, canApprove, selectedBranchId]
  );

  useEffect(() => {
    const controller = new AbortController();
    loadPending(controller.signal);
    return () => controller.abort();
  }, [loadPending]);

  const handleDecision = async (item: HrRequestDto, decision: 'APPROVE' | 'REJECT', comment: string) => {
    if (decision === 'REJECT' && !comment.trim()) {
      setError('Vui lòng nhập ghi chú lý do khi từ chối đơn.');
      return;
    }
    setBusyId(item.id);
    setError(null);
    setFeedback(null);
    try {
      const updated = await webAdminApi.decideApproval(token, item.id, {
        decision,
        expectedVersion: item.version,
        comment: comment.trim() || 'Đã xử lý trên cổng quản trị',
      });
      setItems((prev) => prev.filter((x) => x.id !== item.id));
      setSelectedItem(null);
      setDecisionNote('');
      setFeedback(
        `Đã ${decision === 'APPROVE' ? 'phê duyệt' : 'từ chối'} đơn của ${updated.requesterName} (${formatRequestStatusLabel(updated.status)}).`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể xử lý đơn lúc này.');
    } finally {
      setBusyId(null);
    }
  };

  if (!canApprove) {
    return (
      <Card title="Phê duyệt đơn từ & Giải trình">
        <StateNotice
          kind="empty"
          message="Tài khoản hiện tại thuộc nhóm Nhân viên nên không có quyền phê duyệt. Vui lòng đăng nhập bằng tài khoản Quản lý để xử lý đơn."
        />
      </Card>
    );
  }

  const filtered = items.filter((item) => filterType === 'ALL' || item.requestType === filterType);

  return (
    <div className="space-y-5">
      {feedback && <StateNotice kind="success" message={feedback} />}
      {error && <StateNotice kind="error" message={error} onRetry={() => loadPending()} />}

      <Card
        title={`Hàng chờ phê duyệt (${items.length})`}
        subtitle="Kiểm tra phiên bản đồng bộ tự động để ngăn duyệt trùng đơn"
        action={
          <button
            type="button"
            onClick={() => loadPending()}
            disabled={loading}
            className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs font-semibold text-zinc-700 hover:bg-zinc-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
            Tải lại
          </button>
        }
      >
        {/* Filter Pills */}
        <div className="mb-4 flex flex-wrap gap-2">
          {[
            { key: 'ALL', label: `Tất cả (${items.length})` },
            { key: 'SHIFT_SWAP', label: 'Đổi ca' },
            { key: 'LEAVE', label: 'Nghỉ phép' },
            { key: 'OVERTIME', label: 'Tăng ca' },
            { key: 'CORRECTION', label: 'Giải trình công' },
            { key: 'FACE_REENROLLMENT', label: 'Đăng ký lại khuôn mặt' },
            { key: 'RESIGNATION', label: 'Nghỉ việc' },
          ].map((f) => (
            <button
              key={f.key}
              type="button"
              onClick={() => setFilterType(f.key)}
              className={`cursor-pointer rounded-full px-3.5 py-1.5 text-xs font-semibold transition-colors ${
                filterType === f.key
                  ? 'bg-teal-600 text-white'
                  : 'bg-zinc-100 text-zinc-600 hover:bg-zinc-200/80'
              }`}
            >
              {f.label}
            </button>
          ))}
        </div>

        {loading ? (
          <StateNotice kind="loading" message="Đang tải danh sách đơn chờ phê duyệt..." />
        ) : filtered.length === 0 ? (
          <StateNotice
            kind="empty"
            message="Hiện không có đơn nào đang chờ phê duyệt trong mục này."
          />
        ) : (
          <div className="overflow-x-auto rounded-xl border border-zinc-200">
            <table className="w-full min-w-[700px] border-collapse text-left text-sm">
              <thead className="bg-zinc-50 text-xs text-zinc-500">
                <tr>
                  <th className="border-b border-zinc-200 px-4 py-3 font-semibold">Nhân sự</th>
                  <th className="border-b border-zinc-200 px-4 py-3 font-semibold">Loại đơn</th>
                  <th className="border-b border-zinc-200 px-4 py-3 font-semibold">Nội dung &amp; Lý do</th>
                  <th className="border-b border-zinc-200 px-4 py-3 font-semibold">Trạng thái</th>
                  <th className="border-b border-zinc-200 px-4 py-3 text-right font-semibold">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-zinc-100 bg-white">
                {filtered.map((item) => {
                  const isBusy = busyId === item.id;
                  return (
                    <tr key={item.id} className="hover:bg-zinc-50/70">
                      <td className="px-4 py-3.5 font-semibold text-zinc-950">{item.requesterName}</td>
                      <td className="px-4 py-3.5">
                        <StatusBadge label={formatRequestTypeLabel(item.requestType)} tone="teal" />
                      </td>
                      <td className="max-w-md px-4 py-3.5">
                        <p className="font-medium text-zinc-900">{item.summary}</p>
                        <p className="mt-0.5 text-xs text-zinc-500">{item.reason}</p>
                      </td>
                      <td className="px-4 py-3.5">
                        <StatusBadge label={formatRequestStatusLabel(item.status)} tone="warning" />
                      </td>
                      <td className="px-4 py-3.5">
                        <div className="flex items-center justify-end gap-2">
                          <button
                            type="button"
                            onClick={() => {
                              setSelectedItem(item);
                              setDecisionNote('');
                            }}
                            className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-zinc-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-zinc-700 hover:bg-zinc-50"
                          >
                            <Eye className="h-3.5 w-3.5" aria-hidden="true" />
                            Chi tiết
                          </button>
                          <button
                            type="button"
                            disabled={isBusy}
                            onClick={() => handleDecision(item, 'APPROVE', 'Đã phê duyệt nhanh')}
                            className="inline-flex cursor-pointer items-center gap-1 rounded-lg bg-teal-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-teal-700 disabled:opacity-50"
                          >
                            <Check className="h-3.5 w-3.5" aria-hidden="true" />
                            Duyệt
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      {/* Slide-over Detail & Proof Viewer Drawer */}
      {selectedItem && (
        <div
          className="fixed inset-0 z-50 flex justify-end bg-zinc-950/40 backdrop-blur-[1px]"
          role="dialog"
          aria-modal="true"
          aria-labelledby="approval-drawer-title"
        >
          <div className="flex h-full w-full max-w-md flex-col bg-white shadow-xl">
            <div className="flex items-center justify-between border-b border-zinc-200 px-6 py-4">
              <div>
                <h3 id="approval-drawer-title" className="font-display text-base font-bold text-zinc-950">
                  Chi tiết phê duyệt
                </h3>
                <p className="text-xs text-zinc-500">{formatRequestTypeLabel(selectedItem.requestType)}</p>
              </div>
              <button
                type="button"
                onClick={() => setSelectedItem(null)}
                aria-label="Đóng chi tiết phê duyệt"
                className="cursor-pointer rounded-lg p-1.5 text-zinc-500 hover:bg-zinc-100"
              >
                <X className="h-5 w-5" aria-hidden="true" />
              </button>
            </div>

            <div className="flex-1 space-y-5 overflow-y-auto p-6">
              <div>
                <p className="text-xs font-medium text-zinc-500">Người gửi yêu cầu</p>
                <p className="mt-1 text-base font-semibold text-zinc-950">{selectedItem.requesterName}</p>
              </div>

              <div className="rounded-xl border border-red-200 bg-red-50/70 p-4">
                <p className="text-xs font-semibold text-red-900">{selectedItem.summary}</p>
                <p className="mt-1.5 text-xs leading-relaxed text-red-800">{selectedItem.reason}</p>
              </div>

              <div className="rounded-xl border border-zinc-200 bg-zinc-50/70 p-4 text-xs text-zinc-700 space-y-1.5">
                <p className="font-semibold text-zinc-900">Thông tin hồ sơ đơn</p>
                <p>
                  Ngày gửi:{' '}
                  <span className="font-medium text-zinc-900">
                    {new Date(selectedItem.createdAt).toLocaleString('vi-VN')}
                  </span>
                </p>
                <p>
                  Phiên bản đồng bộ:{' '}
                  <span className="font-medium text-zinc-900 tabular-nums">v{selectedItem.version}</span>
                </p>
                {selectedItem.requestType === 'CORRECTION' && (
                  <p className="mt-2 inline-flex items-center gap-1.5 text-teal-700">
                    <ImageIcon className="h-3.5 w-3.5" aria-hidden="true" />
                    Đã đối chiếu điều kiện bằng chứng từ hệ thống chấm công.
                  </p>
                )}
              </div>

              <div>
                <label htmlFor="manager-decision-note" className="block text-xs font-semibold text-zinc-700">
                  Ghi chú phản hồi của Quản lý / HR (bắt buộc nếu từ chối)
                </label>
                <textarea
                  id="manager-decision-note"
                  rows={3}
                  value={decisionNote}
                  onChange={(e) => setDecisionNote(e.target.value)}
                  placeholder="Nhập lý do phê duyệt hoặc từ chối..."
                  className="mt-1.5 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 p-3 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                />
              </div>
            </div>

            <div className="flex gap-3 border-t border-zinc-200 p-4">
              <button
                type="button"
                disabled={busyId === selectedItem.id}
                onClick={() => handleDecision(selectedItem, 'REJECT', decisionNote)}
                className="flex-1 cursor-pointer rounded-xl border border-red-200 bg-red-50 px-4 py-2.5 text-sm font-semibold text-red-700 transition-colors hover:bg-red-100 disabled:opacity-50"
              >
                Từ chối
              </button>
              <button
                type="button"
                disabled={busyId === selectedItem.id}
                onClick={() =>
                  handleDecision(selectedItem, 'APPROVE', decisionNote || 'Phê duyệt & giữ nguyên công')
                }
                className="flex-1 cursor-pointer rounded-xl bg-teal-600 px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-teal-700 disabled:opacity-50"
              >
                Phê duyệt &amp; Giữ công
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
