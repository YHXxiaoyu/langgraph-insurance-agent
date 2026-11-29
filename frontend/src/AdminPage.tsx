import { SafetyCertificateOutlined } from '@ant-design/icons';
import {
  Alert,
  Button,
  Descriptions,
  Drawer,
  Input,
  InputNumber,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Timeline,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useState } from 'react';

import {
  ApiError,
  adminDownloadClaimMaterial,
  adminGetClaim,
  adminListClaimMaterials,
  adminListClaims,
  adminTransitionClaim,
  errorText,
} from './api';
import { dateText, fileSize, moneyOf } from './insuranceCards';
import type { AdminClaim, AuthSession, ClaimMaterial, ClaimStatusLog } from './types';

const STATUS_LABELS: Record<string, string> = {
  submitted: '待受理',
  reviewing: '审核中',
  approved: '已通过',
  rejected: '已拒赔',
  paid: '已赔付',
};

const STATUS_COLORS: Record<string, string> = {
  submitted: 'gold',
  reviewing: 'blue',
  approved: 'green',
  rejected: 'red',
  paid: 'green',
};

const STATUS_OPTIONS = [
  { value: '', label: '全部状态' },
  ...Object.entries(STATUS_LABELS).map(([value, label]) => ({ value, label })),
];

const CLAIM_TYPE_LABELS: Record<string, string> = {
  medical: '医疗',
  accident: '意外',
  critical_illness: '重疾',
  life: '身故',
};

const PAGE_SIZE = 10;

interface AdminPageProps {
  session: AuthSession;
  onLogout: () => void;
  onSessionExpired: () => void;
}

/**
 * 理赔审核台。
 * <p>
 * 只有 role=operator 的用户会看到入口；真正的权限在后端 /api/v1/admin/** 上。
 * 这是项目里唯一按角色跨用户查询的页面，所以单独一个路由，不和用户中心混。
 */
export function AdminPage({ session, onLogout, onSessionExpired }: AdminPageProps) {
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(1);
  const [total, setTotal] = useState(0);
  const [claims, setClaims] = useState<AdminClaim[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const [detail, setDetail] = useState<AdminClaim | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [materials, setMaterials] = useState<ClaimMaterial[]>([]);

  // 通过 / 拒赔需要额外输入，用一个弹窗承载
  const [action, setAction] = useState<{ claim: AdminClaim; type: 'approve' | 'reject' } | null>(null);
  const [amount, setAmount] = useState<number | null>(null);
  const [note, setNote] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);
    adminListClaims({ status: status || undefined, page, pageSize: PAGE_SIZE })
      .then((result) => {
        if (!alive) return;
        setClaims(result.items);
        setTotal(result.total);
        if (result.pages > 0 && page > result.pages) setPage(1);
      })
      .catch((reason) => {
        if (!alive) return;
        if (reason instanceof ApiError && reason.status === 401) {
          onSessionExpired();
          return;
        }
        setError(errorText(reason, '理赔队列加载失败'));
      })
      .finally(() => {
        if (alive) setLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [status, page, reloadKey]);

  async function openDetail(claim: AdminClaim) {
    setDetailLoading(true);
    setMaterials([]);
    try {
      // 详情和材料一起拉：审核员要看着材料做决定
      const [claimDetail, materialList] = await Promise.all([
        adminGetClaim(claim.id),
        adminListClaimMaterials(claim.id),
      ]);
      setDetail(claimDetail);
      setMaterials(materialList);
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 401) {
        onSessionExpired();
        return;
      }
      setActionError(errorText(reason, '详情加载失败'));
    } finally {
      setDetailLoading(false);
    }
  }

  async function move(claim: AdminClaim, next: string, extra?: { settledAmount?: number; note?: string }) {
    setSubmitting(true);
    setActionError(null);
    try {
      await adminTransitionClaim(claim.id, { status: next, ...extra });
      setAction(null);
      setReloadKey((value) => value + 1);
      if (detail?.id === claim.id) {
        setDetail(await adminGetClaim(claim.id));
      }
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 401) {
        onSessionExpired();
        return;
      }
      setActionError(errorText(reason, '操作失败，请稍后重试'));
    } finally {
      setSubmitting(false);
    }
  }

  function openAction(claim: AdminClaim, type: 'approve' | 'reject') {
    setAction({ claim, type });
    setAmount(type === 'approve' ? Number(claim.amount ?? 0) || null : null);
    setNote('');
    setActionError(null);
  }

  function submitAction() {
    if (!action) return;
    if (action.type === 'approve') {
      void move(action.claim, 'approved', { settledAmount: amount ?? undefined });
    } else {
      void move(action.claim, 'rejected', { note: note.trim() });
    }
  }

  const columns: ColumnsType<AdminClaim> = [
    {
      title: '理赔单号',
      dataIndex: 'claim_number',
      render: (_value, record) => (
        <div>
          <strong>{record.claim_number || record.id}</strong>
          <div className="admin-sub">{record.product_name || '保险产品'}</div>
        </div>
      ),
    },
    { title: '用户', dataIndex: 'username', width: 120, render: (value) => value || '—' },
    {
      title: '类型',
      dataIndex: 'claim_type',
      width: 90,
      render: (value) => CLAIM_TYPE_LABELS[String(value)] ?? value ?? '—',
    },
    {
      title: '申请 / 核定',
      width: 150,
      render: (_value, record) => (
        <div>
          <div>¥{moneyOf(record.amount)}</div>
          {record.settled_amount !== null && record.settled_amount !== undefined ? (
            <div className="admin-sub">核定 ¥{moneyOf(record.settled_amount)}</div>
          ) : null}
        </div>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (value) => (
        <Tag color={STATUS_COLORS[String(value)] ?? 'default'}>
          {STATUS_LABELS[String(value)] ?? value}
        </Tag>
      ),
    },
    {
      title: '提交时间',
      dataIndex: 'submitted_at',
      width: 120,
      render: (value) => dateText(value),
    },
    {
      title: '操作',
      width: 220,
      render: (_value, record) => {
        const current = String(record.status ?? '');
        return (
          <Space size={6} wrap>
            <Button size="small" onClick={() => void openDetail(record)}>详情</Button>
            {current === 'submitted' ? (
              <Button size="small" type="primary" loading={submitting && action?.claim.id === record.id}
                onClick={() => void move(record, 'reviewing')}>
                开始审核
              </Button>
            ) : null}
            {current === 'reviewing' ? (
              <>
                <Button size="small" type="primary" onClick={() => openAction(record, 'approve')}>通过</Button>
                <Button size="small" danger onClick={() => openAction(record, 'reject')}>拒赔</Button>
              </>
            ) : null}
            {current === 'approved' ? (
              <Button size="small" type="primary" onClick={() => void move(record, 'paid')}>确认赔付</Button>
            ) : null}
          </Space>
        );
      },
    },
  ];

  return (
    <div className="application-page">
      <header className="advisor-header">
        <div className="brand">
          <span className="brand__mark"><SafetyCertificateOutlined /></span>
          <span><strong>安心保</strong><small>理赔审核台</small></span>
        </div>
        <div>
          <span>{session.user.displayName || session.user.username}</span>
          <Button onClick={onLogout}>退出登录</Button>
        </div>
      </header>

      <main className="application-shell">
        <section className="application-header">
          <span>运营后台</span>
          <h1>{loading ? '正在加载理赔队列' : `共 ${total} 条理赔`}</h1>
          <p>审核与赔付由运营推进；每次状态变化都会记录操作人和理由。</p>
        </section>

        <div className="admin-toolbar">
          <Select
            value={status}
            options={STATUS_OPTIONS}
            style={{ width: 160 }}
            onChange={(value) => {
              setStatus(value);
              setPage(1);
            }}
          />
        </div>

        {error ? (
          <Alert
            showIcon
            type="error"
            message="理赔队列加载失败"
            description={error}
            action={<Button onClick={() => setReloadKey((value) => value + 1)}>重新加载</Button>}
          />
        ) : null}

        {actionError && !action ? (
          <Alert showIcon type="error" message={actionError} style={{ marginBottom: 12 }} />
        ) : null}

        <Table<AdminClaim>
          rowKey="id"
          loading={loading}
          columns={columns}
          dataSource={claims}
          locale={{ emptyText: '当前筛选下没有理赔' }}
          pagination={{
            current: page,
            pageSize: PAGE_SIZE,
            total,
            showSizeChanger: false,
            onChange: setPage,
          }}
        />
      </main>

      <Drawer
        title={detail ? `理赔 ${detail.claim_number || detail.id}` : '理赔详情'}
        open={detail !== null}
        onClose={() => {
          setDetail(null);
          setMaterials([]);
        }}
        width={560}
        loading={detailLoading}
      >
        {detail ? (
          <>
            <Descriptions column={1} size="small" bordered>
              <Descriptions.Item label="用户">{detail.username || '—'}</Descriptions.Item>
              <Descriptions.Item label="产品">{detail.product_name || '—'}</Descriptions.Item>
              <Descriptions.Item label="保单号">{detail.policy_number || '—'}</Descriptions.Item>
              <Descriptions.Item label="类型">
                {CLAIM_TYPE_LABELS[String(detail.claim_type)] ?? detail.claim_type ?? '—'}
              </Descriptions.Item>
              <Descriptions.Item label="申请金额">¥{moneyOf(detail.amount)}</Descriptions.Item>
              <Descriptions.Item label="核定金额">
                {detail.settled_amount === null || detail.settled_amount === undefined
                  ? '—'
                  : `¥${moneyOf(detail.settled_amount)}`}
              </Descriptions.Item>
              <Descriptions.Item label="状态">
                <Tag color={STATUS_COLORS[String(detail.status)] ?? 'default'}>
                  {STATUS_LABELS[String(detail.status)] ?? detail.status}
                </Tag>
              </Descriptions.Item>
              <Descriptions.Item label="事故经过">{detail.description || '—'}</Descriptions.Item>
            </Descriptions>

            <h3 className="admin-section-title">理赔材料</h3>
            {!detailLoading && materials.length === 0 ? (
              <div className="admin-sub">用户还没有上传材料</div>
            ) : null}
            <div className="material-list">
              {materials.map((material) => (
                <div className="material-item" key={material.id}>
                  <div>
                    <div className="material-item__name">{material.original_name || '材料'}</div>
                    <div className="material-item__meta">
                      {fileSize(material.size_bytes)} · {dateText(material.created_at)}
                    </div>
                  </div>
                  <Button
                    size="small"
                    onClick={() => void adminDownloadClaimMaterial(detail.id, material.id)}
                  >
                    下载
                  </Button>
                </div>
              ))}
            </div>

            <h3 className="admin-section-title">状态流水</h3>
            <Timeline
              items={(detail.logs ?? []).map((log: ClaimStatusLog) => ({
                color: STATUS_COLORS[String(log.to_status)] ?? 'gray',
                children: (
                  <div>
                    <strong>
                      {STATUS_LABELS[String(log.from_status)] ?? log.from_status}
                      {' → '}
                      {STATUS_LABELS[String(log.to_status)] ?? log.to_status}
                    </strong>
                    <div className="admin-sub">
                      {log.operator_name || '系统'} · {dateTimeText(log.created_at)}
                    </div>
                    {log.note ? <div>{log.note}</div> : null}
                  </div>
                ),
              }))}
            />
          </>
        ) : null}
      </Drawer>

      <Modal
        open={action !== null}
        title={action?.type === 'approve' ? '审核通过' : '拒赔'}
        okText={action?.type === 'approve' ? '确认通过' : '确认拒赔'}
        cancelText="取消"
        confirmLoading={submitting}
        okButtonProps={{
          danger: action?.type === 'reject',
          disabled: action?.type === 'approve' ? !amount || amount <= 0 : note.trim().length === 0,
        }}
        onOk={submitAction}
        onCancel={() => setAction(null)}
      >
        {actionError ? <Alert showIcon type="error" message={actionError} style={{ marginBottom: 12 }} /> : null}
        {action?.type === 'approve' ? (
          <div>
            <p>申请金额 ¥{moneyOf(action.claim.amount)}，请填写核定赔付金额：</p>
            <InputNumber
              value={amount}
              min={0.01}
              step={100}
              style={{ width: '100%' }}
              onChange={(value) => setAmount(value ?? null)}
            />
          </div>
        ) : (
          <div>
            <p>拒赔理由会展示给用户，请写清楚原因：</p>
            <Input.TextArea
              rows={3}
              maxLength={500}
              showCount
              value={note}
              onChange={(event) => setNote(event.target.value)}
              placeholder="例如：材料不全，缺少出院小结"
            />
          </div>
        )}
      </Modal>
    </div>
  );
}

/** 流水的完整时间：2026-11-29 16:30:12 */
function dateTimeText(value: unknown): string {
  const text = value === null || value === undefined ? '' : String(value);
  return text ? text.replace('T', ' ').slice(0, 19) : '—';
}
