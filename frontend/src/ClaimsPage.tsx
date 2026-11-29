import { ArrowLeftOutlined, SafetyCertificateOutlined } from '@ant-design/icons';
import { Alert, Button, Drawer, Empty, Input, InputNumber, Pagination, Select, Skeleton, Spin, message } from 'antd';
import { useEffect, useState } from 'react';

import {
  ApiError,
  createClaim,
  deleteClaimMaterial,
  downloadClaimMaterial,
  errorText,
  getClaimMaterials,
  getPolicy,
  listClaimMaterials,
  listClaims,
  uploadClaimMaterial,
} from './api';
import { dateText, fileSize, moneyOf } from './insuranceCards';
import { NotificationBell } from './NotificationBell';
import type { AuthSession, Claim, ClaimMaterial, ClaimMaterials, Policy } from './types';

interface ClaimsPageProps {
  session: AuthSession;
  onBack: () => void;
  onSessionExpired: () => void;
  onOpenPolicies: () => void;
}

const CLAIM_TYPE_LABELS: Record<string, string> = {
  medical: '医疗',
  accident: '意外',
  critical_illness: '重疾',
  life: '身故',
};

const CLAIM_TYPE_OPTIONS = Object.entries(CLAIM_TYPE_LABELS).map(([value, label]) => ({
  value,
  label,
}));

const CLAIM_STATUS_LABELS: Record<string, string> = {
  submitted: '已提交',
  reviewing: '审核中',
  approved: '已通过',
  rejected: '已拒赔',
  paid: '已赔付',
};

/**
 * 按险种给出的常见材料清单。
 * 这里没有做附件上传，只是把"要准备什么"讲清楚 —— 材料口径以条款和保司要求为准。
 */
/**
 * 生成一次提交的幂等键。
 * crypto.randomUUID 需要安全上下文（localhost / https），
 * 线上如果走 http 会拿不到，这里留一个退路。
 */
function newRequestId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `req-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

const CLAIM_MATERIALS: Record<string, string[]> = {
  medical: ['住院病历、出院小结', '医疗费用发票原件', '费用明细清单', '身份证件、本人银行卡'],
  critical_illness: ['二级以上医院诊断证明', '病理报告或影像检查报告', '住院病历', '身份证件、本人银行卡'],
  accident: ['事故证明（如交通事故认定书）', '门急诊病历与检查报告', '医疗费用票据', '身份证件、本人银行卡'],
  life: ['死亡证明或户籍注销证明', '受益人与被保险人关系证明', '身份证件、本人银行卡'],
};

/** 状态 → 徽标颜色，复用保单卡的样式类 */
const CLAIM_STATUS_CLASS: Record<string, string> = {
  submitted: 'pending',
  reviewing: 'pending',
  approved: 'active',
  paid: 'active',
  rejected: 'expired',
};

/**
 * 我的理赔。
 * 带 policy_id 进来时先显示报案表单（从「我的保单」点「申请理赔」过来的），
 * 没带就直接看历史记录。
 */
export function ClaimsPage({ session, onBack, onSessionExpired, onOpenPolicies }: ClaimsPageProps) {
  const params = new URLSearchParams(window.location.search);
  const policyId = params.get('policy_id');

  const [claims, setClaims] = useState<Claim[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [page, setPage] = useState(1);
  const [total, setTotal] = useState(0);

  /** 当前保单：带 policy_id 进来时按 id 查这一张，不拉整个列表 */
  const [policy, setPolicy] = useState<Policy | null>(null);
  const [policyLoading, setPolicyLoading] = useState(Boolean(policyId));

  const PAGE_SIZE = 10;

  // 报案表单
  const [claimType, setClaimType] = useState('medical');
  const [amount, setAmount] = useState<number | null>(null);
  const [description, setDescription] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitted, setSubmitted] = useState<Claim | null>(null);
  // 幂等键：同一次提交重试时复用，成功后再换一个新的
  const [requestId, setRequestId] = useState(() => newRequestId());

  // 材料抽屉（和上面 AI 生成的材料清单是两回事）
  const [materialClaim, setMaterialClaim] = useState<Claim | null>(null);
  const [materialFiles, setMaterialFiles] = useState<ClaimMaterial[]>([]);
  const [materialFilesLoading, setMaterialFilesLoading] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [materialError, setMaterialError] = useState<string | null>(null);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);
    listClaims(page, PAGE_SIZE)
      .then((result) => {
        if (!alive) return;
        setClaims(result.items);
        setTotal(result.total);
        // 数据变少后当前页可能超出范围，退回第 1 页
        if (result.pages > 0 && page > result.pages) {
          setPage(1);
        }
      })
      .catch((reason) => {
        if (!alive) return;
        if (reason instanceof ApiError && reason.status === 401) {
          onSessionExpired();
          return;
        }
        setError(errorText(reason, '理赔数据加载失败'));
      })
      .finally(() => {
        if (alive) setLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [reloadKey, page]);

  // 带 policy_id 进来时单独查这张保单 —— 分页之后不能再从列表里翻
  useEffect(() => {
    if (!policyId) return;
    let alive = true;
    setPolicyLoading(true);
    getPolicy(policyId)
      .then((result) => {
        if (alive) setPolicy(result);
      })
      .catch((reason) => {
        if (!alive) return;
        if (reason instanceof ApiError && reason.status === 401) {
          onSessionExpired();
          return;
        }
        // 404 或其它错误都按"找不到这张保单"处理，报案表单不展示
        setPolicy(null);
      })
      .finally(() => {
        if (alive) setPolicyLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [policyId]);

  // 保单险种能对上理赔类型时，默认选中它（医疗险默认"医疗"）
  useEffect(() => {
    if (policy?.category && CLAIM_TYPE_LABELS[policy.category]) {
      setClaimType(policy.category);
    }
  }, [policy?.id]);

  // 材料清单由 Agent 依据条款生成；失败时前端用静态兜底清单
  const [materials, setMaterials] = useState<ClaimMaterials | null>(null);
  const [materialsLoading, setMaterialsLoading] = useState(false);
  useEffect(() => {
    if (!policyId) return;
    let alive = true;
    setMaterialsLoading(true);
    getClaimMaterials(policyId)
      .then((result) => {
        if (alive) setMaterials(result);
      })
      .catch(() => {
        // 生成失败不影响报案，静默回落到静态清单
      })
      .finally(() => {
        if (alive) setMaterialsLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [policyId]);

  async function submit() {
    if (!policy || submitting) return;
    setSubmitting(true);
    setSubmitError(null);
    try {
      const created = await createClaim({
        policyId: policy.id,
        requestId,
        claimType,
        amount: amount === null ? undefined : amount,
        description: description.trim() || undefined,
      });
      setSubmitted(created);
      // 这一笔已经落库，下一次报案要用新的 requestId，否则会被判成重复提交
      setRequestId(newRequestId());
      // 报案成功后回到第 1 页并重新拉列表，保证总数和分页都准确
      setPage(1);
      setReloadKey((value) => value + 1);
      setAmount(null);
      setDescription('');
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 401) {
        onSessionExpired();
        return;
      }
      setSubmitError(errorText(reason, '提交失败，请稍后重试'));
    } finally {
      setSubmitting(false);
    }
  }

  // ==================== 材料 ====================

  async function openMaterials(claim: Claim) {
    setMaterialClaim(claim);
    setMaterialFiles([]);
    setMaterialError(null);
    setMaterialFilesLoading(true);
    try {
      setMaterialFiles(await listClaimMaterials(claim.id));
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 401) {
        onSessionExpired();
        return;
      }
      setMaterialError(errorText(reason, '材料加载失败'));
    } finally {
      setMaterialFilesLoading(false);
    }
  }

  async function refreshMaterials(claimId: string) {
    setMaterialFiles(await listClaimMaterials(claimId));
  }

  async function handleUpload(file: File) {
    if (!materialClaim) return;
    setUploading(true);
    setMaterialError(null);
    try {
      await uploadClaimMaterial(materialClaim.id, file);
      await refreshMaterials(materialClaim.id);
      message.success('材料已上传');
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 401) {
        onSessionExpired();
        return;
      }
      setMaterialError(errorText(reason, '上传失败'));
    } finally {
      setUploading(false);
    }
  }

  async function handleDeleteMaterial(material: ClaimMaterial) {
    if (!materialClaim) return;
    setMaterialError(null);
    try {
      await deleteClaimMaterial(materialClaim.id, material.id);
      await refreshMaterials(materialClaim.id);
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 401) {
        onSessionExpired();
        return;
      }
      setMaterialError(errorText(reason, '删除失败'));
    }
  }

  async function handleDownloadMaterial(material: ClaimMaterial) {
    if (!materialClaim) return;
    try {
      await downloadClaimMaterial(materialClaim.id, material.id);
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 401) {
        onSessionExpired();
        return;
      }
      setMaterialError(errorText(reason, '下载失败'));
    }
  }

  const materialWritable = materialClaim
    ? ['submitted', 'reviewing'].includes(String(materialClaim.status ?? 'submitted'))
    : false;

  return (
    <div className="application-page">
      <header className="advisor-header">
        <div className="brand">
          <span className="brand__mark"><SafetyCertificateOutlined /></span>
          <span><strong>安心保</strong><small>我的理赔</small></span>
        </div>
        <div>
          <NotificationBell />
          <span>{session.user.displayName || session.user.username}</span>
          <Button onClick={onOpenPolicies}>我的保单</Button>
          <Button icon={<ArrowLeftOutlined />} onClick={onBack}>返回商城</Button>
        </div>
      </header>

      <main className="application-shell">
        <section className="application-header">
          <span>理赔服务</span>
          <h1>{loading ? '正在加载你的理赔记录' : `共 ${total} 条理赔记录`}</h1>
          <p>受理后由保险公司审核赔付，进度以理赔单号为准；有疑问可以在智能顾问里问理赔流程和材料。</p>
        </section>

        {error ? (
          <Alert
            showIcon
            type="error"
            message="理赔数据加载失败"
            description={error}
            action={<Button onClick={() => setReloadKey((value) => value + 1)}>重新加载</Button>}
          />
        ) : null}

        {loading ? <Skeleton active paragraph={{ rows: 4 }} /> : null}

        {/* 报案表单：只有从保单卡片点「申请理赔」带 policy_id 进来才显示 */}
        {!loading && policyId && !policyLoading ? (
          policy ? (
            <section className="application-flow" style={{ marginBottom: 16 }}>
              <h2 style={{ margin: 0 }}>申请理赔</h2>
              <div className="quote-result">
                <div>
                  <strong>{policy.product_name || '保险产品'}</strong>
                  <span className="quote-result__note">　保单号 {policy.policy_number || '—'}</span>
                </div>
                <span className="quote-result__note">
                  保障期间 {dateText(policy.effective_at)} 至 {dateText(policy.expires_at)}
                </span>
              </div>

              {submitted ? (
                <Alert
                  showIcon
                  type="success"
                  message={`理赔已受理，单号 ${submitted.claim_number ?? '—'}`}
                  description="请留意保险公司来电或短信通知；可以在下方列表里查看状态。"
                />
              ) : (
                <>
                  {/* 材料清单：优先用 Agent 依据条款生成的结果，失败时回落到静态清单 */}
                  {materialsLoading ? (
                    <div className="claim-materials">
                      <span><Spin size="small" />　正在依据条款生成材料清单…</span>
                    </div>
                  ) : (
                    <ClaimMaterialsBlock policy={policy} materials={materials} />
                  )}

                  <div className="quote-form">
                    <div className="quote-field">
                      <label htmlFor="claim-type">理赔类型</label>
                      <Select
                        id="claim-type"
                        value={claimType}
                        options={CLAIM_TYPE_OPTIONS}
                        onChange={(value) => setClaimType(value)}
                      />
                    </div>
                    <div className="quote-field">
                      <label htmlFor="claim-amount">
                        申请金额<span className="quote-unit">元，可留空</span>
                      </label>
                      <InputNumber
                        id="claim-amount"
                        value={amount}
                        min={0}
                        step={100}
                        style={{ width: '100%' }}
                        onChange={(value) => setAmount(value ?? null)}
                      />
                    </div>
                  </div>
                  <div className="quote-field">
                    <label htmlFor="claim-desc">
                      事故经过<span className="quote-unit">就诊医院、时间、经过</span>
                    </label>
                    <Input.TextArea
                      id="claim-desc"
                      rows={3}
                      maxLength={1000}
                      showCount
                      value={description}
                      onChange={(event) => setDescription(event.target.value)}
                      placeholder="例如：2026-11-20 因急性阑尾炎在 XX 医院住院 5 天，已出院"
                    />
                  </div>

                  {submitError ? <Alert showIcon type="error" message={submitError} /> : null}

                  <div className="application-actions">
                    <Button type="primary" loading={submitting} onClick={() => void submit()}>
                      提交理赔申请
                    </Button>
                  </div>
                </>
              )}
            </section>
          ) : (
            <Alert showIcon type="warning" message="找不到这张保单" description="请回到「我的保单」重新选择。" />
          )
        ) : null}

        {!loading && !error && total === 0 ? (
          <Empty description="还没有理赔记录。在「我的保单」里选一张保障中的保单，点「申请理赔」。" />
        ) : null}

        <div className="policy-card-grid">
          {claims.map((claim) => (
            <ClaimCard claim={claim} key={claim.id} onMaterials={(target) => void openMaterials(target)} />
          ))}
        </div>

        {total > PAGE_SIZE ? (
          <Pagination
            className="products-pagination"
            current={page}
            pageSize={PAGE_SIZE}
            total={total}
            showSizeChanger={false}
            onChange={setPage}
          />
        ) : null}
      </main>

      <Drawer
        title={materialClaim ? `理赔材料 · ${materialClaim.claim_number || ''}` : '理赔材料'}
        open={materialClaim !== null}
        onClose={() => setMaterialClaim(null)}
        width={460}
      >
        <p className="material-hint">
          支持 PDF、JPG、PNG，单个不超过 10MB，一次理赔最多 10 个。
          {materialWritable ? null : ' 理赔已结案，材料不能再修改。'}
        </p>

        <input
          id="claim-material-file"
          type="file"
          accept=".pdf,.jpg,.jpeg,.png"
          hidden
          onChange={(event) => {
            const file = event.target.files?.[0];
            event.target.value = '';
            if (file) void handleUpload(file);
          }}
        />
        <Button
          type="primary"
          loading={uploading}
          disabled={!materialWritable}
          onClick={() => document.getElementById('claim-material-file')?.click()}
        >
          上传材料
        </Button>

        {materialError ? (
          <Alert showIcon type="error" message={materialError} style={{ marginTop: 12 }} />
        ) : null}

        {materialFilesLoading ? <Skeleton active paragraph={{ rows: 2 }} /> : null}

        {!materialFilesLoading && materialFiles.length === 0 ? (
          <Empty description="还没有上传材料" style={{ marginTop: 20 }} />
        ) : null}

        <div className="material-list">
          {materialFiles.map((material) => (
            <div className="material-item" key={material.id}>
              <div>
                <div className="material-item__name">{material.original_name || '材料'}</div>
                <div className="material-item__meta">
                  {fileSize(material.size_bytes)} · {dateText(material.created_at)}
                </div>
              </div>
              <div className="material-actions">
                <Button size="small" onClick={() => void handleDownloadMaterial(material)}>下载</Button>
                {materialWritable ? (
                  <Button size="small" danger onClick={() => void handleDeleteMaterial(material)}>
                    删除
                  </Button>
                ) : null}
              </div>
            </div>
          ))}
        </div>
      </Drawer>
    </div>
  );
}

/**
 * 材料清单展示。
 * Agent 生成成功时用它的结果（note 里写明依据哪段条款）；
 * 生成失败或返回为空时，回落到按险种写死的静态清单 —— 不能因为模型不可用就让人没法报案。
 */
function ClaimMaterialsBlock({
  policy,
  materials,
}: {
  policy: Policy;
  materials: ClaimMaterials | null;
}) {
  const generated = materials?.items ?? [];
  const fallback = CLAIM_MATERIALS[String(policy.category ?? '')] ?? [];
  const items = generated.length ? generated : fallback;
  if (items.length === 0) return null;

  return (
    <div className="claim-materials">
      <strong>{generated.length ? '根据条款整理的材料清单' : '一般需要准备的材料'}</strong>
      <ul>
        {items.map((item) => (
          <li key={item}>{item}</li>
        ))}
      </ul>
      <span className="quote-result__note">
        {generated.length
          ? `${materials?.note || '依据条款整理'}；最终以保险公司核赔要求为准。`
          : '最终以保险公司核赔要求为准；材料不全会影响审核时效。'}
      </span>
    </div>
  );
}

function ClaimCard({ claim, onMaterials }: {
  claim: Claim;
  onMaterials?: (claim: Claim) => void;
}) {
  const status = String(claim.status ?? 'submitted');
  return (
    <article className="policy-card">
      <div className="policy-card__top">
        <div>
          <strong>{claim.product_name || '保险产品'}</strong>
          <span>{claim.claim_number || '理赔单号待生成'}</span>
        </div>
        <em className={`policy-status policy-status--${CLAIM_STATUS_CLASS[status] ?? 'pending'}`}>
          {CLAIM_STATUS_LABELS[status] ?? status}
        </em>
      </div>
      <dl>
        <div>
          <dt>理赔类型</dt>
          <dd>{CLAIM_TYPE_LABELS[String(claim.claim_type)] ?? claim.claim_type ?? '—'}</dd>
        </div>
        <div>
          <dt>保单号</dt>
          <dd>{claim.policy_number || '—'}</dd>
        </div>
        <div>
          <dt>申请金额</dt>
          <dd>{claim.amount === null || claim.amount === undefined ? '未填写' : `¥${moneyOf(claim.amount)}`}</dd>
        </div>
        {claim.settled_amount !== null && claim.settled_amount !== undefined ? (
          <div>
            <dt>核定金额</dt>
            <dd>¥{moneyOf(claim.settled_amount)}</dd>
          </div>
        ) : null}
        <div>
          <dt>提交时间</dt>
          <dd>{dateText(claim.submitted_at)}</dd>
        </div>
        {claim.description ? (
          <div style={{ gridColumn: '1 / -1' }}>
            <dt>事故经过</dt>
            <dd>{claim.description}</dd>
          </div>
        ) : null}
      </dl>
      {onMaterials ? (
        <div className="application-actions">
          <Button size="small" onClick={() => onMaterials(claim)}>材料</Button>
        </div>
      ) : null}
    </article>
  );
}
