'use client';

import React, { useEffect, useState } from 'react';
import { Building2, Briefcase, Coffee, Layers, MapPin, Plus, Save, Wifi, X } from 'lucide-react';
import { BranchDto, OrgType, webAdminApi } from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';
import { GeofenceRadarPreview } from '../../shared/ui/DashboardCharts';

interface BranchesPanelProps {
  token: string;
  branches: BranchDto[];
  userRole?: string;
  orgType?: OrgType;
  onOrgTypeChange?: (next: OrgType) => void;
  onBranchUpdated: (branch: BranchDto) => void;
  onBranchCreated?: (branch: BranchDto) => void;
}

const ORG_MODES: Array<{
  key: OrgType;
  title: string;
  desc: string;
  badge: string;
  icon: React.ComponentType<{ className?: string }>;
}> = [
  {
    key: 'OFFICE',
    title: 'Doanh nghiệp Văn phòng',
    desc: 'Ưu tiên ca hành chính, giờ linh hoạt (Flextime), nghỉ trưa cố định; vẫn hỗ trợ Part-time/Thực tập sinh.',
    badge: 'Khối Office',
    icon: Briefcase,
  },
  {
    key: 'CAFE',
    title: 'Quán Cafe / Chuỗi F&B',
    desc: 'Hỗ trợ cả Full-time 8h cố định (Cửa hàng trưởng/Thu ngân) lẫn ca xoay, ca gãy, ca ngắn 4h–6h & ca mở.',
    badge: 'Khối F&B',
    icon: Coffee,
  },
  {
    key: 'HYBRID',
    title: 'Mô hình Kết hợp',
    desc: 'Quản lý đồng thời chi nhánh Văn phòng HQ và chuỗi chi nhánh Quán Cafe theo từng cơ sở.',
    badge: 'Đa mô hình',
    icon: Layers,
  },
];

const RADIUS_PRESETS = [100, 300, 500, 1000];

export function BranchesPanel({
  token,
  branches,
  userRole = 'MANAGER',
  orgType = 'HYBRID',
  onOrgTypeChange,
  onBranchUpdated,
  onBranchCreated,
}: BranchesPanelProps) {
  const upperRole = userRole.toUpperCase();
  const canChangeOrgType = upperRole === 'OWNER' || upperRole === 'ADMIN';
  const canEditBranchWifi = canChangeOrgType || upperRole === 'MANAGER';
  const [selectedId, setSelectedId] = useState<string>(branches[0]?.id || '');
  const selected = branches.find((b) => b.id === selectedId) || branches[0];

  const [lat, setLat] = useState<string>(selected ? String(selected.latitude) : '10.7769');
  const [lon, setLon] = useState<string>(selected ? String(selected.longitude) : '106.7009');
  const [radius, setRadius] = useState<number>(selected ? selected.geofenceRadiusMeters : 500);
  const [bssids, setBssids] = useState<string[]>(selected ? selected.approvedBssids : []);
  const [newBssid, setNewBssid] = useState('');

  const [showCreateForm, setShowCreateForm] = useState(false);
  const [createName, setCreateName] = useState('');
  const [createAddress, setCreateAddress] = useState('');
  const [createType, setCreateType] = useState<'OFFICE' | 'CAFE'>('CAFE');
  const [createLat, setCreateLat] = useState('10.7769');
  const [createLon, setCreateLon] = useState('106.7009');
  const [createRadius, setCreateRadius] = useState(200);
  const [createBssid, setCreateBssid] = useState('');
  const [creatingBranch, setCreatingBranch] = useState(false);

  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  useEffect(() => {
    if (selected) {
      setSelectedId(selected.id);
      setLat(String(selected.latitude));
      setLon(String(selected.longitude));
      setRadius(selected.geofenceRadiusMeters);
      setBssids(selected.approvedBssids || []);
    }
  }, [selected?.id]);

  const handleCreateBranch = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canChangeOrgType || !createName.trim()) return;
    setCreatingBranch(true);
    setError(null);
    setSuccess(null);
    try {
      const initialBssids = createBssid
        .split(',')
        .map((s) => s.trim().toUpperCase())
        .filter(Boolean);
      const created = await webAdminApi.createBranch(token, {
        name: createName.trim(),
        address: createAddress.trim() || undefined,
        branchType: createType,
        latitude: Number(createLat),
        longitude: Number(createLon),
        geofenceRadiusMeters: createRadius,
        approvedBssids: initialBssids,
      });
      onBranchCreated?.(created);
      selectBranch(created);
      setCreateName('');
      setCreateAddress('');
      setCreateBssid('');
      setShowCreateForm(false);
      setSuccess(`Đã tạo chi nhánh mới "${created.name}" thành công.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể tạo chi nhánh mới.');
    } finally {
      setCreatingBranch(false);
    }
  };

  const selectBranch = (b: BranchDto) => {
    setSelectedId(b.id);
    setLat(String(b.latitude));
    setLon(String(b.longitude));
    setRadius(b.geofenceRadiusMeters);
    setBssids(b.approvedBssids || []);
    setError(null);
    setSuccess(null);
  };

  const handleAddBssid = () => {
    const cleaned = newBssid.trim().toUpperCase();
    if (!cleaned) return;
    if (!bssids.includes(cleaned)) {
      setBssids((prev) => [...prev, cleaned]);
    }
    setNewBssid('');
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    setSaving(true);
    setError(null);
    setSuccess(null);
    try {
      const updated = await webAdminApi.updateBranchLocationWifi(token, selected.id, {
        latitude: Number(lat),
        longitude: Number(lon),
        geofenceRadiusMeters: radius,
        approvedBssids: bssids,
      });
      onBranchUpdated(updated);
      setSuccess(`Đã lưu tọa độ GPS & danh sách Wi-Fi cho "${updated.name}". Thay đổi đã đồng bộ xuống ứng dụng di động.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể cập nhật cấu hình chi nhánh.');
    } finally {
      setSaving(false);
    }
  };

  const handleSwitchOrgType = async (next: OrgType) => {
    if (!canChangeOrgType) return;
    setError(null);
    setSuccess(null);
    try {
      const updated = await webAdminApi.updateOrgMode(token, { orgType: next });
      onOrgTypeChange?.(updated.orgType);
      setSuccess(`Đã chuyển mô hình tổ chức sang "${ORG_MODES.find((m) => m.key === next)?.title}". Toàn bộ Bảng ca & Lương đã đồng bộ theo mô hình mới.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể thay đổi mô hình tổ chức.');
    }
  };

  if (branches.length === 0) {
    return (
      <Card title="Chi nhánh, GPS & Wi-Fi BSSID">
        <StateNotice kind="empty" message="Chưa có chi nhánh nào được gán cho tài khoản này." />
      </Card>
    );
  }

  return (
    <div className="space-y-5">
      {success && <StateNotice kind="success" message={success} />}
      {error && <StateNotice kind="error" message={error} />}

      {/* Organization Business Model Selector — OWNER/ADMIN ONLY */}
      {canChangeOrgType ? (
        <Card
          title="Mô hình vận hành Tổ chức"
          subtitle="Chỉ Chủ hệ thống hoặc Quản trị viên mới có thể thay đổi mô hình cho toàn tổ chức"
        >
          <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
            {ORG_MODES.map((mode) => {
              const Icon = mode.icon;
              const active = orgType === mode.key;
              return (
                <button
                  key={mode.key}
                  type="button"
                  onClick={() => handleSwitchOrgType(mode.key)}
                  className={`flex cursor-pointer flex-col items-start rounded-2xl border p-4 text-left transition-colors ${
                    active
                      ? 'border-teal-600 bg-teal-50/60 ring-1 ring-teal-500/30'
                      : 'border-zinc-200 bg-white hover:bg-zinc-50'
                  }`}
                >
                  <div className="flex w-full items-center justify-between gap-2">
                    <div
                      className={`flex h-9 w-9 items-center justify-center rounded-xl ${
                        active ? 'bg-teal-600 text-white' : 'bg-zinc-100 text-zinc-600'
                      }`}
                    >
                      <Icon className="h-4 w-4" aria-hidden="true" />
                    </div>
                    <StatusBadge label={active ? 'Đang kích hoạt' : mode.badge} tone={active ? 'teal' : 'neutral'} />
                  </div>
                  <p className="mt-3 text-sm font-bold text-zinc-950">{mode.title}</p>
                  <p className="mt-1 text-xs leading-relaxed text-zinc-500">{mode.desc}</p>
                </button>
              );
            })}
          </div>
        </Card>
      ) : (
        <div className="rounded-xl border border-teal-200/80 bg-teal-50/70 px-4 py-3 text-xs font-medium text-teal-900">
          {`Tổ chức đang chạy mô hình ${
            ORG_MODES.find((m) => m.key === orgType)?.title || orgType
          }. Quản lý chi nhánh (${branches.map((b) => b.name).join(', ')}) chỉ được cấu hình GPS & Wi-Fi cho chi nhánh được giao.`}
        </div>
      )}

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Branch Selector List */}
        <Card
          className="lg:col-span-5"
          title={`Danh sách chi nhánh (${branches.length})`}
          subtitle="Chọn một chi nhánh để điều chỉnh bán kính GPS và bộ phát Wi-Fi"
          action={
            canChangeOrgType ? (
              <button
                type="button"
                onClick={() => setShowCreateForm((v) => !v)}
                className="inline-flex cursor-pointer items-center gap-1 rounded-xl bg-teal-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-teal-700"
              >
                <Plus className="h-3.5 w-3.5" aria-hidden="true" />
                {showCreateForm ? 'Đóng' : 'Thêm chi nhánh'}
              </button>
            ) : undefined
          }
        >
          {showCreateForm && canChangeOrgType && (
            <form
              onSubmit={handleCreateBranch}
              className="mb-4 space-y-3 rounded-xl border border-teal-200 bg-teal-50/40 p-4"
            >
              <p className="text-xs font-bold text-teal-900">Tạo chi nhánh mới</p>
              <input
                type="text"
                required
                placeholder="Tên chi nhánh (vd: Cafe Quận 3)"
                value={createName}
                onChange={(e) => setCreateName(e.target.value)}
                className="block w-full rounded-lg border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-950"
              />
              <div className="grid grid-cols-2 gap-2">
                <input
                  type="text"
                  placeholder="Địa chỉ"
                  value={createAddress}
                  onChange={(e) => setCreateAddress(e.target.value)}
                  className="block w-full rounded-lg border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-950"
                />
                <select
                  value={createType}
                  onChange={(e) => setCreateType(e.target.value as 'OFFICE' | 'CAFE')}
                  className="block w-full rounded-lg border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-950"
                >
                  <option value="CAFE">Quán Cafe / Cửa hàng</option>
                  <option value="OFFICE">Văn phòng</option>
                </select>
              </div>
              <div className="grid grid-cols-3 gap-2">
                <input
                  type="number"
                  step="any"
                  required
                  value={createLat}
                  onChange={(e) => setCreateLat(e.target.value)}
                  aria-label="Vĩ độ chi nhánh mới"
                  className="block w-full rounded-lg border border-zinc-200 bg-white px-2.5 py-2 text-xs tabular-nums"
                />
                <input
                  type="number"
                  step="any"
                  required
                  value={createLon}
                  onChange={(e) => setCreateLon(e.target.value)}
                  aria-label="Kinh độ chi nhánh mới"
                  className="block w-full rounded-lg border border-zinc-200 bg-white px-2.5 py-2 text-xs tabular-nums"
                />
                <input
                  type="number"
                  min={20}
                  max={1000}
                  required
                  value={createRadius}
                  onChange={(e) => setCreateRadius(Number(e.target.value))}
                  aria-label="Bán kính GPS chi nhánh mới"
                  className="block w-full rounded-lg border border-zinc-200 bg-white px-2.5 py-2 text-xs tabular-nums"
                />
              </div>
              <input
                type="text"
                placeholder="Wi-Fi BSSID ban đầu (ngăn cách dấu phẩy, tùy chọn)"
                value={createBssid}
                onChange={(e) => setCreateBssid(e.target.value)}
                className="block w-full rounded-lg border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-950"
              />
              <button
                type="submit"
                disabled={creatingBranch}
                className="w-full cursor-pointer rounded-lg bg-teal-600 py-2 text-xs font-semibold text-white hover:bg-teal-700 disabled:opacity-50"
              >
                {creatingBranch ? 'Đang tạo chi nhánh...' : 'Xác nhận tạo chi nhánh'}
              </button>
            </form>
          )}
          <div className="space-y-3">
            {branches.map((b) => {
              const active = selected && b.id === selected.id;
              return (
                <button
                  key={b.id}
                  type="button"
                  onClick={() => selectBranch(b)}
                  className={`flex w-full cursor-pointer items-start justify-between gap-3 rounded-xl border p-4 text-left transition-colors ${
                    active
                      ? 'border-teal-500 bg-teal-50/50 ring-1 ring-teal-500/30'
                      : 'border-zinc-200 bg-white hover:bg-zinc-50'
                  }`}
                >
                  <div className="min-w-0">
                    <div className="flex items-center gap-2">
                      <Building2
                        className={`h-4 w-4 shrink-0 ${active ? 'text-teal-600' : 'text-zinc-400'}`}
                        aria-hidden="true"
                      />
                      <p className="truncate text-sm font-semibold text-zinc-950">{b.name}</p>
                    </div>
                    <p className="mt-1.5 text-xs text-zinc-500 tabular-nums">
                      GPS: {b.latitude.toFixed(4)}, {b.longitude.toFixed(4)} · Bán kính {b.geofenceRadiusMeters}m
                    </p>
                    <p className="mt-1 text-xs text-zinc-500">
                      {b.approvedBssids.length} bộ phát Wi-Fi hợp lệ
                    </p>
                  </div>
                  <StatusBadge label="Đang hoạt động" tone="success" />
                </button>
              );
            })}
          </div>
        </Card>

        {/* Branch Editor Form */}
        <Card
          className="lg:col-span-7"
          title={selected ? `Cấu hình: ${selected.name}` : 'Cấu hình địa điểm & Wi-Fi'}
          subtitle="Dùng chung trực tiếp với màn hình Địa điểm & Wi-Fi chuẩn trên Android"
        >
          <div className="mb-5">
            <GeofenceRadarPreview
              branchName={selected ? selected.name : 'Chi nhánh'}
              radiusMeters={radius}
              wifiCount={bssids.length}
            />
          </div>
          <form onSubmit={handleSave} className="space-y-5">
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div>
                <label htmlFor="branch-lat" className="block text-xs font-semibold text-zinc-700">
                  Vĩ độ (Latitude)
                </label>
                <input
                  id="branch-lat"
                  type="number"
                  step="any"
                  required
                  value={lat}
                  onChange={(e) => setLat(e.target.value)}
                  className="mt-1.5 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2.5 text-sm font-medium text-zinc-950 tabular-nums focus:border-teal-600 focus:bg-white"
                />
              </div>
              <div>
                <label htmlFor="branch-lon" className="block text-xs font-semibold text-zinc-700">
                  Kinh độ (Longitude)
                </label>
                <input
                  id="branch-lon"
                  type="number"
                  step="any"
                  required
                  value={lon}
                  onChange={(e) => setLon(e.target.value)}
                  className="mt-1.5 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2.5 text-sm font-medium text-zinc-950 tabular-nums focus:border-teal-600 focus:bg-white"
                />
              </div>
            </div>

            {/* Geofence Radius Presets */}
            <div>
              <span className="block text-xs font-semibold text-zinc-700">
                Phạm vi Geofence cho phép chấm công
              </span>
              <div className="mt-2 grid grid-cols-4 gap-2">
                {RADIUS_PRESETS.map((preset) => {
                  const active = radius === preset;
                  return (
                    <button
                      key={preset}
                      type="button"
                      onClick={() => setRadius(preset)}
                      className={`cursor-pointer rounded-xl border py-2 text-xs font-semibold tabular-nums transition-colors ${
                        active
                          ? 'border-teal-600 bg-teal-50 text-teal-800'
                          : 'border-zinc-200 bg-white text-zinc-600 hover:bg-zinc-50'
                      }`}
                    >
                      {preset}m
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Wi-Fi BSSID Whitelist */}
            <div>
              <label htmlFor="new-bssid" className="block text-xs font-semibold text-zinc-700">
                Danh sách địa chỉ Wi-Fi (BSSID) hợp lệ
              </label>
              <div className="mt-2 flex flex-wrap gap-2">
                {bssids.map((mac) => (
                  <span
                    key={mac}
                    className="inline-flex items-center gap-1.5 rounded-full border border-teal-200 bg-teal-50 px-3 py-1 text-xs font-semibold text-teal-800 tabular-nums"
                  >
                    <Wifi className="h-3.5 w-3.5 text-teal-600" aria-hidden="true" />
                    {mac}
                    <button
                      type="button"
                      onClick={() => setBssids((prev) => prev.filter((x) => x !== mac))}
                      aria-label={`Xóa Wi-Fi ${mac}`}
                      className="cursor-pointer rounded-full p-0.5 text-teal-700 hover:bg-teal-100"
                    >
                      <X className="h-3 w-3" aria-hidden="true" />
                    </button>
                  </span>
                ))}
              </div>
              <div className="mt-2.5 flex gap-2">
                <input
                  id="new-bssid"
                  type="text"
                  value={newBssid}
                  onChange={(e) => setNewBssid(e.target.value)}
                  placeholder="vd: 00:1A:2B:3C:4D:5E"
                  className="flex-1 rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                />
                <button
                  type="button"
                  onClick={handleAddBssid}
                  className="inline-flex cursor-pointer items-center gap-1 rounded-xl border border-zinc-200 bg-white px-3.5 py-2 text-xs font-semibold text-zinc-700 hover:bg-zinc-50"
                >
                  <Plus className="h-4 w-4" aria-hidden="true" />
                  Thêm Wi-Fi
                </button>
              </div>
            </div>

            <div className="flex items-center justify-between gap-3 rounded-xl border border-teal-200/70 bg-teal-50/60 px-4 py-3 text-xs text-teal-900">
              <span className="inline-flex items-center gap-2">
                <MapPin className="h-4 w-4 shrink-0 text-teal-600" aria-hidden="true" />
                Cấu hình mới sẽ có hiệu lực ngay với tất cả nhân viên thuộc chi nhánh này.
              </span>
            </div>

            <button
              type="submit"
              disabled={saving || !canEditBranchWifi}
              className="inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-xl bg-teal-600 px-4 py-3 text-sm font-semibold text-white transition-colors hover:bg-teal-700 disabled:cursor-not-allowed disabled:opacity-60"
            >
              <Save className="h-4 w-4" aria-hidden="true" />
              {saving ? 'Đang lưu cấu hình...' : 'Lưu cấu hình chi nhánh'}
            </button>
          </form>
        </Card>
      </div>
    </div>
  );
}
