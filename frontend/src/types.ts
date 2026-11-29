export type InsuranceCategory = 'medical' | 'critical_illness' | 'life' | 'accident';

export interface Product {
  id: number;
  name: string;
  clause_name: string;
  category: InsuranceCategory;
  insurer: string;
  image_url: string | null;
  description: string;
  min_premium: number;
  max_premium: number | null;
  target_group: string;
  highlights: string[];
  status: string;
}

export interface UserSummary {
  id: number;
  username: string;
  email: string;
  displayName: string | null;
  /** customer / operator；老会话没有这个字段，按普通用户处理 */
  role?: string | null;
}

export interface AuthSession {
  token: string;
  user: UserSummary;
}

/** 登录接口返回的原始结构，Java 侧字段是 snake_case */
export interface LoginResult {
  token: string;
  user_id: number;
  username: string;
  role?: string | null;
}

export interface ChatThread {
  id: string;
  title: string;
  created_at: string;
  updated_at: string;
}

export interface ChatMessage {
  role: 'user' | 'assistant';
  content: string;
  additionalInfo?: AdditionalInfo[];
  additional_info?: unknown;
}

export interface ChatHistory {
  thread_id: string;
  messages: ChatMessage[];
  interrupt: PlanInterrupt | null;
  additional_info?: unknown;
}

export interface PlanInterrupt {
  plan: unknown;
  confirm_info: string;
  action: Array<'approve' | 'reject'>;
}

export interface ClauseSource {
  source_id: string;
  clause_name?: string | null;
  document_name?: string | null;
  section_path?: string | string[] | null;
  clause_no?: string | null;
  content?: string | null;
  score?: number | null;
  [key: string]: unknown;
}

export interface AdditionalProduct {
  id?: number | string;
  plan_id?: string | null;
  product_id?: number | string;
  name?: string;
  product_name?: string;
  category?: string;
  image_url?: string | null;
  description?: string | null;
  min_premium?: number | string | null;
  annual_premium_budget?: number | string | null;
  target_group?: string | null;
  highlights?: string[];
  recommendation_reason?: string | null;
  reason?: string | null;
  status?: string | null;
  [key: string]: unknown;
}

export interface AdditionalPolicy {
  id?: string;
  policy_number?: string | null;
  application_no?: string | null;
  status?: string | null;
  effective_at?: string | null;
  expires_at?: string | null;
  holder_name?: string | null;
  insured_name?: string | null;
  insured_id_no_masked?: string | null;
  insured_phone?: string | null;
  coverage_amount?: number | string | null;
  premium_amount?: number | string | null;
  payment_frequency?: string | null;
  product_id?: number | string;
  product?: AdditionalProduct;
  coverage_snapshot?: Record<string, unknown> | null;
  policy_snapshot?: Record<string, unknown> | null;
  [key: string]: unknown;
}

export type AdditionalInfo =
  | { type: 'clause_sources'; sources: ClauseSource[] }
  | { type: 'products'; title: string; products: AdditionalProduct[] }
  | { type: 'policies'; title: string; policies: AdditionalPolicy[] };

/**
 * 保单，字段与 Java 侧 PolicyVO 的 snake_case 一一对应。
 * <p>
 * 与上面的 AdditionalPolicy 区分开：那个是 Agent 在对话里推出来的
 * additional_info 结构（字段很不固定），这个是「我的保单」页面的真实接口数据。
 */
/** 被保人信息快照，后端存 JSON，字段为 snake_case */
export interface InsuredInfo {
  name?: string | null;
  id_number?: string | null;
  phone?: string | null;
  relationship?: string | null;
}

export interface Policy {
  id: string;
  policy_number?: string | null;
  product_id?: number | string | null;
  product_name?: string | null;
  category?: string | null;
  insurer?: string | null;
  status?: string | null;
  effective_at?: string | null;
  expires_at?: string | null;
  /** 出单时的被保人快照；老保单为 null */
  insured_profile?: InsuredInfo | null;
  created_at?: string | null;
  [key: string]: unknown;
}

/** PATCH .../items/{itemId}/insured 的返回体 */
export interface MarkInsuredResult {
  plan?: unknown;
  policy?: Policy | null;
}

/** 订单项，字段对齐 Java 侧 OrderItem 的 snake_case */
export interface OrderItem {
  plan_id?: string | null;
  plan_item_id?: string | null;
  product_id?: number | string | null;
  product_name?: string | null;
  premium?: number | string | null;
  priority?: number | null;
}

/**
 * 通用分页结果，字段名与 Java 侧 PageVO 的 snake_case 对齐。
 * 产品、订单、保单、理赔四个列表接口都用这一种形状。
 */
export interface PageResult<T> {
  items: T[];
  page: number;
  page_size: number;
  total: number;
  pages: number;
}

/** 支付单，字段对齐 Java 侧 PaymentVO */
export interface Payment {
  id: string;
  payment_number: string;
  order_id: string;
  amount?: number | string | null;
  channel?: string | null;
  status?: string | null;
  pay_url?: string | null;
}

/** 投保订单，字段对齐 Java 侧 OrderVO */
export interface Order {
  id: string;
  order_number?: string | null;
  status?: string | null;
  total_premium?: number | string | null;
  items?: OrderItem[];
  created_at?: string | null;
  updated_at?: string | null;
  [key: string]: unknown;
}

/**
 * 试算表单里的一个字段。
 * 表单长什么样由后端返回的 fields 决定，前端不写死 ——
 * 将来换成真实产品配置，字段变了也不用改这里。
 */
export interface PricingField {
  key: string;
  label: string;
  type: 'number' | 'select' | 'text';
  required?: boolean;
  default?: unknown;
  min?: number;
  max?: number;
  step?: number;
  unit?: string;
  placeholder?: string;
  options?: Array<{ value: string; label: string }>;
}

export interface PricingForm {
  pricing_mode?: string | null;
  product_id?: number | string | null;
  product_name?: string | null;
  currency?: string | null;
  fields?: PricingField[];
  note?: string | null;
}

/** 理赔申请，字段对齐 Java 侧 ClaimVO */
export interface Claim {
  id: string;
  claim_number?: string | null;
  policy_id?: string | null;
  policy_number?: string | null;
  product_id?: number | string | null;
  product_name?: string | null;
  claim_type?: string | null;
  amount?: number | string | null;
  /** 审核通过后的核定金额；审核前为 null */
  settled_amount?: number | string | null;
  description?: string | null;
  status?: string | null;
  submitted_at?: string | null;
  updated_at?: string | null;
  [key: string]: unknown;
}

/** 理赔材料元数据；文件本体在 OSS，不暴露对象 key */
export interface ClaimMaterial {
  id: string;
  claim_id?: string | null;
  original_name?: string | null;
  content_type?: string | null;
  size_bytes?: number | string | null;
  created_at?: string | null;
}

/** 站内信 */
export interface Notification {
  id: string;
  type?: string | null;
  title?: string | null;
  content?: string | null;
  ref_type?: string | null;
  ref_id?: string | null;
  read?: boolean;
  read_at?: string | null;
  created_at?: string | null;
}

export interface UnreadCount {
  count: number;
}

/** 理赔状态流水 */
export interface ClaimStatusLog {
  from_status?: string | null;
  to_status?: string | null;
  operator_id?: number | null;
  operator_name?: string | null;
  note?: string | null;
  created_at?: string | null;
}

/** 审核端看到的理赔 */
export interface AdminClaim extends Claim {
  user_id?: number | null;
  username?: string | null;
  logs?: ClaimStatusLog[];
}

/** 理赔材料清单，字段对齐 Java 侧 ClaimMaterialsVO */
export interface ClaimMaterials {
  product_id?: number | string | null;
  items?: string[];
  note?: string | null;
  /** true = 由条款生成；false = 生成失败，前端用兜底清单 */
  generated?: boolean;
}

/** 一次试算结果，字段对齐 Java 侧 PremiumQuoteVO */
export interface PremiumQuote {
  id: string;
  product_id?: number | string | null;
  product_name?: string | null;
  category?: string | null;
  total_premium?: number | string | null;
  pricing_mode?: string | null;
  breakdown?: {
    base_premium?: number | string | null;
    coverage_factor?: number | string | null;
    age_factor?: number | string | null;
    gender_factor?: number | string | null;
    social_security_factor?: number | string | null;
    total_premium?: number | string | null;
    explain?: string[];
    [key: string]: unknown;
  } | null;
  params?: Record<string, unknown> | null;
  expires_at?: string | null;
  created_at?: string | null;
}
