import { readSession } from './auth';
import type {
  AdminClaim,
  ChatHistory,
  ChatThread,
  Claim,
  ClaimMaterial,
  ClaimMaterials,
  InsuranceCategory,
  LoginResult,
  Notification,
  Order,
  PageResult,
  Payment,
  PlanInterrupt,
  Policy,
  PremiumQuote,
  PricingForm,
  Product,
  UnreadCount,
} from './types';

export const API_BASE = '/api/v1';

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    /** 后端链路 ID，用户报错时把这串发过来就能 grep 到整条日志 */
    readonly traceId?: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

/** 从响应头取后端链路 ID；Java 的 TraceIdFilter 在每个响应上都写了这个头 */
function traceIdOf(response: Response): string | undefined {
  return response.headers.get('x-trace-id') ?? undefined;
}

/**
 * 把任意异常转成展示给用户的一句话。
 * 有 traceId 就附在后面——用户截图发过来，运维直接按这串查日志。
 */
export function errorText(reason: unknown, fallback: string): string {
  const message = reason instanceof Error ? reason.message : fallback;
  const traceId = reason instanceof ApiError ? reason.traceId : undefined;
  return traceId ? `${message}（错误编号 ${traceId}）` : message;
}

type RawBody = Record<string, unknown> | null;

/**
 * 取当前登录令牌。
 * 没有令牌就直接抛 401 —— 页面上的 isUnauthorized 分支会统一把用户送回登录。
 */
function authHeaders(): Record<string, string> {
  const token = readSession()?.token;
  if (!token) {
    throw new ApiError('登录已过期，请重新登录', 401);
  }
  return { Authorization: `Bearer ${token}` };
}

/**
 * 统一拆掉 Java 的 R<T> 外壳。
 * Java 所有接口都是 {code, msg, data}，业务代码只关心 data；
 * 错误信息也在这里翻译成 ApiError，调用方不用各自解析。
 */
async function unwrap<T>(response: Response): Promise<T> {
  const body = (await response.json().catch(() => null)) as RawBody;

  if (!response.ok) {
    const message =
      typeof body?.msg === 'string'
        ? body.msg
        : typeof body?.message === 'string'
          ? body.message
          : '请求失败，请稍后重试';
    throw new ApiError(message, response.status, traceIdOf(response));
  }
  if (response.status === 204 || body === null) {
    return undefined as T;
  }
  // 有 code + data 就是 R<T> 外壳，拆开再返回
  if (typeof body.code === 'number' && 'data' in body) {
    if (body.code !== 200) {
      throw new ApiError(
        typeof body.msg === 'string' ? body.msg : '请求失败，请稍后重试',
        body.code,
        traceIdOf(response),
      );
    }
    return body.data as T;
  }
  return body as unknown as T;
}

/** 公开接口：不需要登录，例如产品目录 */
async function publicRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...init?.headers,
    },
  });
  return unwrap<T>(response);
}

/** 需要登录的接口：自动带上 Bearer 令牌 */
async function authorizedRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...authHeaders(),
      ...init?.headers,
    },
  });
  return unwrap<T>(response);
}

export async function login(username: string, password: string): Promise<LoginResult> {
  const response = await fetch(`${API_BASE}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  return unwrap<LoginResult>(response);
}

/**
 * 运营登录：独立入口，只接受 role=operator 的账号。
 * 客户登录接口会拒绝运营账号，两边互不串门。
 */
export async function adminLogin(username: string, password: string): Promise<LoginResult> {
  const response = await fetch(`${API_BASE}/admin/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  return unwrap<LoginResult>(response);
}

/**
 * 注册。Java 侧成功后直接返回 token，所以注册完不需要再登录一次。
 * 用户名 3~80 位、密码 6~64 位，规则在后端也有同样的校验。
 */
export async function register(
  username: string,
  email: string,
  password: string,
): Promise<LoginResult> {
  const response = await fetch(`${API_BASE}/auth/register`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, email, password }),
  });
  return unwrap<LoginResult>(response);
}

export function listProducts(
  category: InsuranceCategory | 'all',
  page: number,
  pageSize: number,
  signal?: AbortSignal,
): Promise<PageResult<Product>> {
  const params = new URLSearchParams();
  if (category !== 'all') {
    params.set('category', category);
  }
  params.set('page', String(page));
  params.set('pageSize', String(pageSize));
  return publicRequest<PageResult<Product>>(`/products?${params.toString()}`, { signal });
}

export function getInsurancePlan(planId: string): Promise<unknown> {
  return authorizedRequest<unknown>(`/insurance-plans/${encodeURIComponent(planId)}`);
}

/** 我的保单，Java 侧已按生效时间倒序并做了到期状态懒更新 */
export function listPolicies(page = 1, pageSize = 10): Promise<PageResult<Policy>> {
  return authorizedRequest<PageResult<Policy>>(
    `/policies?page=${page}&pageSize=${pageSize}`,
  );
}

/** 保单详情：理赔页只需要这一张，不用把整个列表拉回来 */
export function getPolicy(policyId: string): Promise<Policy> {
  return authorizedRequest<Policy>(`/policies/${encodeURIComponent(policyId)}`);
}

/**
 * 下单：只传方案和要投保的明细 id，保费由 Java 从方案里读，前端不做定价。
 * 同一方案同一批明细重复调用会返回同一张订单（Java 侧有幂等键）。
 */
export function createOrder(input: {
  planId: string;
  itemIds: string[];
  /** 被保人信息：下单必填，出单后写进保单快照 */
  insured: {
    name: string;
    idNumber: string;
    phone: string;
    relationship: string;
  };
  threadId?: string;
  /** 试算结果 id：带上它，订单金额就按试算价算，而不是方案项的预算价 */
  quoteId?: string;
}): Promise<Order> {
  return authorizedRequest<Order>('/orders', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

/**
 * 直接投保：产品 + 试算报价下单，不经过 AI 方案。
 * 价格只能来自试算（quoteId 必填），这样订单金额永远有唯一来源。
 */
export function createDirectOrder(input: {
  productId: string;
  quoteId: string;
  /** 被保人信息：下单必填，出单后写进保单快照 */
  insured: {
    name: string;
    idNumber: string;
    phone: string;
    relationship: string;
  };
  threadId?: string;
}): Promise<Order> {
  return authorizedRequest<Order>('/orders/direct', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

/**
 * 创建支付单：金额由后端从订单取，前端不能定价。
 * 同一订单已有待支付单时，后端会直接返回那一张。
 */
export function createPayment(orderId: string): Promise<Payment> {
  return authorizedRequest<Payment>('/payments', {
    method: 'POST',
    body: JSON.stringify({ orderId }),
  });
}

/**
 * 模拟收银台支付：让后端模拟"渠道支付成功并回调"。
 * 真实接渠道后这个接口会被删掉，改成跳转 payment.pay_url。
 */
export function mockPayment(paymentNumber: string): Promise<Payment> {
  return authorizedRequest<Payment>(
    `/payments/${encodeURIComponent(paymentNumber)}/mock-pay`,
    { method: 'POST' },
  );
}

/** 我的订单，按下单时间倒序，分页 */
export function listOrders(page = 1, pageSize = 10): Promise<PageResult<Order>> {
  return authorizedRequest<PageResult<Order>>(
    `/orders?page=${page}&pageSize=${pageSize}`,
  );
}

/**
 * 取消订单。只有待支付的订单能取消；取消后幂等键会被释放，
 * 用户可以重新下单（重新试算后价格会更新）。
 */
export function cancelOrder(orderId: string): Promise<Order> {
  return authorizedRequest<Order>(`/orders/${encodeURIComponent(orderId)}/cancel`, {
    method: 'POST',
  });
}

/** 我的理赔记录，按提交时间倒序，分页 */
export function listClaims(page = 1, pageSize = 10): Promise<PageResult<Claim>> {
  return authorizedRequest<PageResult<Claim>>(
    `/claims?page=${page}&pageSize=${pageSize}`,
  );
}

/** 我的站内信，按时间倒序，分页 */
export function listNotifications(page = 1, pageSize = 10): Promise<PageResult<Notification>> {
  return authorizedRequest<PageResult<Notification>>(
    `/notifications?page=${page}&pageSize=${pageSize}`,
  );
}

/** 未读数量，头部铃铛的徽标用 */
export function notificationUnreadCount(): Promise<UnreadCount> {
  return authorizedRequest<UnreadCount>('/notifications/unread-count');
}

/** 标记一条已读 */
export function markNotificationRead(notificationId: string): Promise<void> {
  return authorizedRequest<void>(
    `/notifications/${encodeURIComponent(notificationId)}/read`,
    { method: 'POST' },
  );
}

/** 全部已读 */
export function markAllNotificationsRead(): Promise<void> {
  return authorizedRequest<void>('/notifications/read-all', { method: 'POST' });
}

/** 理赔材料列表 */
export function listClaimMaterials(claimId: string): Promise<ClaimMaterial[]> {
  return authorizedRequest<ClaimMaterial[]>(
    `/claims/${encodeURIComponent(claimId)}/materials`,
  );
}

/** 上传材料：multipart，不能手动设置 Content-Type（浏览器要带 boundary） */
export async function uploadClaimMaterial(
  claimId: string,
  file: File,
): Promise<ClaimMaterial> {
  const form = new FormData();
  form.append('file', file);
  const response = await fetch(
    `${API_BASE}/claims/${encodeURIComponent(claimId)}/materials`,
    { method: 'POST', headers: authHeaders(), body: form },
  );
  return unwrap<ClaimMaterial>(response);
}

/** 删除材料：理赔结案后后端会拒绝 */
export function deleteClaimMaterial(claimId: string, materialId: string): Promise<void> {
  return authorizedRequest<void>(
    `/claims/${encodeURIComponent(claimId)}/materials/${encodeURIComponent(materialId)}`,
    { method: 'DELETE' },
  );
}

/** 下载材料：带令牌 fetch，拿到 blob 后触发浏览器下载 */
export function downloadClaimMaterial(claimId: string, materialId: string): Promise<void> {
  return downloadFile(
    `/claims/${encodeURIComponent(claimId)}/materials/${encodeURIComponent(materialId)}/download`,
  );
}

/** 审核端：某条理赔的材料列表 */
export function adminListClaimMaterials(claimId: string): Promise<ClaimMaterial[]> {
  return authorizedRequest<ClaimMaterial[]>(
    `/admin/claims/${encodeURIComponent(claimId)}/materials`,
  );
}

/** 审核端：下载材料 */
export function adminDownloadClaimMaterial(claimId: string, materialId: string): Promise<void> {
  return downloadFile(
    `/admin/claims/${encodeURIComponent(claimId)}/materials/${encodeURIComponent(materialId)}/download`,
  );
}

/** 文件下载：鉴权 fetch → blob → 触发保存，文件名从 Content-Disposition 取 */
async function downloadFile(path: string): Promise<void> {
  const response = await fetch(`${API_BASE}${path}`, { headers: authHeaders() });
  if (!response.ok) {
    const body = (await response.json().catch(() => null)) as RawBody | null;
    throw new ApiError(
      typeof body?.msg === 'string' ? body.msg : '下载失败，请稍后重试',
      response.status,
      traceIdOf(response),
    );
  }
  const blob = await response.blob();
  const filename = filenameOf(response.headers.get('Content-Disposition'));
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

function filenameOf(disposition: string | null): string {
  if (!disposition) return 'material';
  // Java 的 ContentDisposition 会输出 filename*=UTF-8''%E4%B8%AD%E6%96%87.pdf
  const star = /filename\*=UTF-8''([^;]+)/i.exec(disposition);
  if (star) return decodeURIComponent(star[1]);
  const plain = /filename="?([^";]+)"?/i.exec(disposition);
  return plain ? plain[1] : 'material';
}

/** 审核端：理赔队列，可按状态筛选 */
export function adminListClaims(params: {
  status?: string;
  page?: number;
  pageSize?: number;
}): Promise<PageResult<AdminClaim>> {
  const search = new URLSearchParams();
  if (params.status) search.set('status', params.status);
  search.set('page', String(params.page ?? 1));
  search.set('pageSize', String(params.pageSize ?? 10));
  return authorizedRequest<PageResult<AdminClaim>>(`/admin/claims?${search.toString()}`);
}

/** 审核端：理赔详情（带状态流水） */
export function adminGetClaim(claimId: string): Promise<AdminClaim> {
  return authorizedRequest<AdminClaim>(`/admin/claims/${encodeURIComponent(claimId)}`);
}

/** 审核端：推进状态；非法迁移或并发冲突会返回 409 */
export function adminTransitionClaim(
  claimId: string,
  input: { status: string; settledAmount?: number; note?: string },
): Promise<AdminClaim> {
  return authorizedRequest<AdminClaim>(
    `/admin/claims/${encodeURIComponent(claimId)}/status`,
    { method: 'PATCH', body: JSON.stringify(input) },
  );
}

/**
 * 按保单生成理赔材料清单（依据条款，由 Agent 生成并缓存）。
 * 第一次调用要检索 + 调模型，可能需要几秒。
 */
export function getClaimMaterials(policyId: string): Promise<ClaimMaterials> {
  return authorizedRequest<ClaimMaterials>(
    `/policies/${encodeURIComponent(policyId)}/claim-materials`,
  );
}

/**
 * 提交理赔申请。保单必须是本人的、保障中的，
 * 否则 Java 会直接拒绝（不属于我的保单返回 404）。
 */
export function createClaim(input: {
  policyId: string;
  /** 这一次提交的唯一 id：重试必须复用，成功后换新的，后端靠它做幂等 */
  requestId: string;
  claimType: string;
  amount?: number;
  description?: string;
}): Promise<Claim> {
  return authorizedRequest<Claim>('/claims', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

/** 试算表单定义：哪些字段、默认值、选项，全由后端给 */
export function getPricingForm(productId: string): Promise<PricingForm> {
  return authorizedRequest<PricingForm>(
    `/products/${encodeURIComponent(productId)}/pricing-form`,
  );
}

/**
 * 试算保费。结果会落库并带 24 小时有效期，
 * 返回里的 breakdown.explain 是给用户看的算式，一行一条。
 */
export function createPremiumQuote(input: {
  productId: string;
  age: number;
  gender: string;
  coverageAmount: number;
  socialSecurity?: string;
  occupationClass?: string;
}): Promise<PremiumQuote> {
  return authorizedRequest<PremiumQuote>('/premium-quotes', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function listChatThreads(): Promise<ChatThread[]> {
  return authorizedRequest<ChatThread[]>('/chat-threads');
}

export function createChatThread(title = '保险咨询'): Promise<ChatThread> {
  return authorizedRequest<ChatThread>('/chat-threads', {
    method: 'POST',
    body: JSON.stringify({ title }),
  });
}

export function getChatHistory(threadId: string): Promise<ChatHistory> {
  return authorizedRequest<ChatHistory>(`/chat-threads/${threadId}/messages`);
}

export function renameChatThread(threadId: string, title: string): Promise<ChatThread> {
  return authorizedRequest<ChatThread>(`/chat-threads/${threadId}`, {
    method: 'PATCH',
    body: JSON.stringify({ title }),
  });
}

export async function deleteChatThread(threadId: string): Promise<void> {
  await authorizedRequest<void>(`/chat-threads/${threadId}`, {
    method: 'DELETE',
  });
}

export async function streamChat(
  threadId: string,
  input: { message?: string; decision?: Record<string, unknown> },
  handlers: {
    onMessage: (chunk: string) => void;
    onAdditionalInfo?: (info: unknown) => void;
    onInterrupt?: (interrupt: PlanInterrupt) => void;
    onError?: (message: string) => void;
  },
): Promise<void> {
  const response = await fetch(`${API_BASE}/chat`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...authHeaders(),
    },
    // Java 的 ChatRequestDTO 用 @JsonProperty("thread_id") 接这个字段
    body: JSON.stringify({ thread_id: threadId, ...input }),
  });
  const traceId = traceIdOf(response);
  if (!response.ok || !response.body) {
    const error = (await response.json().catch(() => null)) as RawBody;
    const message =
      typeof error?.msg === 'string'
        ? error.msg
        : typeof error?.message === 'string'
          ? error.message
          : '消息发送失败，请稍后重试';
    throw new ApiError(message, response.status, traceId);
  }

  // SSE 里的 event:error（Python 侧模型全挂）同样要带上 traceId，
  // 否则用户只能看到"模型服务暂时不可用"，没法定位到具体是哪次请求
  const sseHandlers = traceId
    ? {
        ...handlers,
        onError: (message: string) => handlers.onError?.(`${message}（错误编号 ${traceId}）`),
      }
    : handlers;

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  while (true) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    const parts = buffer.split(/\r?\n\r?\n/);
    buffer = parts.pop() ?? '';
    parts.forEach((eventText) => handleSseEvent(eventText, sseHandlers));
  }
  if (buffer.trim()) {
    handleSseEvent(buffer, sseHandlers);
  }
}

function handleSseEvent(
  eventText: string,
  handlers: {
    onMessage: (chunk: string) => void;
    onAdditionalInfo?: (info: unknown) => void;
    onInterrupt?: (interrupt: PlanInterrupt) => void;
    onError?: (message: string) => void;
  },
) {
  const lines = eventText.split(/\r?\n/);
  const event = lines.find((line) => line.startsWith('event:'))?.slice(6).trim();
  const data = lines
    .filter((line) => line.startsWith('data:'))
    .map((line) => line.slice(5).trimStart())
    .join('\n');
  if (!data) return;
  if (event === 'message') {
    handlers.onMessage(parseSseMessage(data));
    return;
  }
  if (event === 'error') {
    // Java 在 Python 不可用时推一条 event:error，以前这里没处理，
    // 前端只会看到气泡一直空着，不知道发生了什么
    handlers.onError?.(parseSseMessage(data));
    return;
  }
  if (event === 'interrupt') {
    const interrupt = parseInterrupt(data);
    if (interrupt) handlers.onInterrupt?.(interrupt);
    return;
  }
  if (event === 'additional_info') {
    handlers.onAdditionalInfo?.(parseJsonLike(data) ?? data);
  }
}

function parseSseMessage(data: string): string {
  try {
    const value = JSON.parse(data) as unknown;
    return typeof value === 'string' ? value : JSON.stringify(value);
  } catch {
    return data;
  }
}

function parseInterrupt(data: string): PlanInterrupt | null {
  const parsed = parseJsonLike(data);
  const value = Array.isArray(parsed) ? parsed[0] : parsed;
  if (!value || typeof value !== 'object') return null;
  const candidate = value as Partial<PlanInterrupt>;
  if (!('plan' in candidate) || typeof candidate.confirm_info !== 'string') return null;
  return {
    plan: candidate.plan,
    confirm_info: candidate.confirm_info,
    action: Array.isArray(candidate.action)
      ? candidate.action.filter((item): item is 'approve' | 'reject' =>
          item === 'approve' || item === 'reject',
        )
      : ['approve', 'reject'],
  };
}

function parseJsonLike(data: string): unknown {
  try {
    return JSON.parse(data);
  } catch {
    return null;
  }
}
