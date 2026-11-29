import {
  CustomerServiceOutlined,
  LoginOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons';
import { Alert, Button, Empty, Modal, Pagination, Segmented, Skeleton, message } from 'antd';
import { useEffect, useState } from 'react';

import { errorText, listProducts } from './api';
import { AuthModal } from './AuthModal';
import { CATEGORY_LABELS } from './categoryLabels';
import { NotificationBell } from './NotificationBell';
import { ProductCard } from './ProductCard';
import type { AuthSession, InsuranceCategory, Product } from './types';

type CategoryFilter = InsuranceCategory | 'all';

const CATEGORY_OPTIONS: Array<{ label: string; value: CategoryFilter }> = [
  { label: '全部', value: 'all' },
  { label: '医疗险', value: 'medical' },
  { label: '重疾险', value: 'critical_illness' },
  { label: '寿险', value: 'life' },
  { label: '意外险', value: 'accident' },
];

/** 每页条数：与商品网格的 3 列 × 2 行对齐，最后一行不会缺角 */
const PAGE_SIZE = 6;

interface HomePageProps {
  session: AuthSession | null;
  initialAuthOpen?: boolean;
  onAuthenticated: (session: AuthSession) => void;
  onLogout: () => void;
  onConsult: () => void;
  /** 从产品详情点「咨询顾问」：带上这款产品的开场问题跳到顾问页 */
  onConsultProduct: (prompt: string) => void;
  /** 从产品详情点「立即投保」：不经顾问，直接进投保页 */
  onApplyProduct: (productId: string) => void;
  onOpenPolicies: () => void;
  onOpenOrders: () => void;
  onOpenClaims: () => void;
}

/** 从产品详情跳到顾问时，替用户写好的第一句话 */
function buildConsultPrompt(product: Product): string {
  const category = CATEGORY_LABELS[product.category] ?? '保险';
  return `我想咨询「${product.name}」这款产品（${category}，${product.insurer}），`
    + '想了解它具体保什么、适合什么人、投保有什么注意事项。';
}

export function HomePage({
  session,
  initialAuthOpen = false,
  onAuthenticated,
  onLogout,
  onConsult,
  onConsultProduct,
  onApplyProduct,
  onOpenPolicies,
  onOpenOrders,
  onOpenClaims,
}: HomePageProps) {
  const [category, setCategory] = useState<CategoryFilter>('all');
  const [products, setProducts] = useState<Product[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  // 已经登录时不需要再弹登录框（例如普通用户手工访问 /admin 落回首页）
  const [authOpen, setAuthOpen] = useState(initialAuthOpen && !session);
  // 从 URL 直接进受保护页面时只弹登录框，不该顺手把用户带去顾问页
  const [consultAfterLogin, setConsultAfterLogin] = useState(false);
  const [selectedProduct, setSelectedProduct] = useState<Product | null>(null);
  // 「服务保障」不再是页面锚点：点开是一个说明投保 / 理赔流程的弹窗
  const [serviceOpen, setServiceOpen] = useState(false);
  // 未登录时点了产品详情的「咨询顾问」：把这句开场白存住，登录完接着用
  const [pendingAsk, setPendingAsk] = useState<string | null>(null);
  const [pendingApply, setPendingApply] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [page, setPage] = useState(1);
  const [total, setTotal] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError(null);
    listProducts(category, page, PAGE_SIZE, controller.signal)
      .then((result) => {
        setProducts(result.items);
        setTotal(result.total);
        // 切险种后当前页可能超出范围（比如在第 2 页切到只有 1 页的险种）
        if (result.pages > 0 && page > result.pages) {
          setPage(1);
        }
      })
      .catch((reason) => {
        if (reason instanceof DOMException && reason.name === 'AbortError') return;
        setError(errorText(reason, '产品加载失败'));
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [category, page, reloadKey]);

  function openAuth(continueToAdvisor = false) {
    setConsultAfterLogin(continueToAdvisor);
    setAuthOpen(true);
  }

  /** 产品详情里的「立即投保」：没登录先登录，登录完直接进投保页 */
  function applyProduct(product: Product) {
    setSelectedProduct(null);
    const id = String(product.id);
    if (session) {
      onApplyProduct(id);
      return;
    }
    setPendingApply(id);
    setPendingAsk(null);
    setConsultAfterLogin(false);
    setAuthOpen(true);
    message.warning('请先登录后再投保');
  }

  function consult() {
    if (session) {
      onConsult();
      return;
    }
    openAuth(true);
  }

  /**
   * 产品详情里的「咨询顾问」。
   * 和顶部的「让顾问帮我选」不同：那个是空手进顾问页，这个要带上产品，
   * 所以先把开场问题备好，未登录的话等登录完再带着它跳过去。
   */
  function consultProduct(product: Product) {
    const prompt = buildConsultPrompt(product);
    setSelectedProduct(null);
    if (session) {
      onConsultProduct(prompt);
      return;
    }
    setPendingAsk(prompt);
    setAuthOpen(true);
  }

  function authenticated(nextSession: AuthSession) {
    onAuthenticated(nextSession);
    setAuthOpen(false);
    if (pendingApply) {
      const id = pendingApply;
      setPendingApply(null);
      onApplyProduct(id);
      return;
    }
    if (pendingAsk) {
      const prompt = pendingAsk;
      setPendingAsk(null);
      onConsultProduct(prompt);
      return;
    }
    if (consultAfterLogin) onConsult();
    setConsultAfterLogin(false);
  }

  return (
    <div className="page-shell">
      <header className="site-header">
        <div className="site-header__inner">
          <a className="brand" href="/" aria-label="安心保首页">
            <span className="brand__mark"><SafetyCertificateOutlined /></span>
            <span><strong>安心保</strong><small>保险优选平台</small></span>
          </a>
          <nav className="site-nav" aria-label="主导航">
            <a className="is-active" href="#products">保险产品</a>
            <a
              href="#service"
              onClick={(event) => {
                event.preventDefault();
                setServiceOpen(true);
              }}
            >
              服务保障
            </a>
            {/*
              三个个人中心入口只对已登录用户展示：未登录时只保留
              「保险产品 / 服务保障」，避免点了才发现进不去。
              用 <a> 而不是 Button 是为了复用 .site-nav a 的样式；
              preventDefault 是因为这个 SPA 走 pushState 路由。
            */}
            {session ? (
              <>
                <a
                  href="/policies"
                  onClick={(event) => {
                    event.preventDefault();
                    onOpenPolicies();
                  }}
                >
                  我的保单
                </a>
                <a
                  href="/orders"
                  onClick={(event) => {
                    event.preventDefault();
                    onOpenOrders();
                  }}
                >
                  我的订单
                </a>
                <a
                  href="/claims"
                  onClick={(event) => {
                    event.preventDefault();
                    onOpenClaims();
                  }}
                >
                  我的理赔
                </a>
              </>
            ) : null}
          </nav>
          <div className="site-actions">
            {session ? (
              <>
                <NotificationBell />
                <span className="user-name">{session.user.displayName || session.user.username}</span>
                <Button type="text" onClick={onLogout}>退出</Button>
              </>
            ) : (
              <>
                <Button type="text" icon={<LoginOutlined />} onClick={() => openAuth()}>
                  登录
                </Button>
              </>
            )}
          </div>
        </div>
      </header>

      <main>
        <section className="intro-band">
          <div>
            <h1>选对保障，更从容地面对生活</h1>
            <p>汇集多家保险公司产品，按需求清晰比较，保费以实际试算结果为准。</p>
          </div>
          <Button type="primary" ghost icon={<CustomerServiceOutlined />} onClick={consult}>
            让顾问帮我选
          </Button>
        </section>

        <section className="products-section" id="products">
          <div className="products-heading">
            <div>
              <h2>保险产品</h2>
              <p>根据保障需求选择合适的产品类型</p>
            </div>
            <span>{loading ? '正在加载' : `共 ${total} 款产品`}</span>
          </div>
          <div className="category-filter" aria-label="按保险类型筛选">
            <Segmented<CategoryFilter>
              value={category}
              options={CATEGORY_OPTIONS}
              onChange={(value) => {
                // 切险种后必须回到第 1 页，否则可能停在一个不存在的页码上
                setCategory(value);
                setPage(1);
              }}
            />
          </div>

          {error ? (
            <Alert
              className="products-alert"
              type="error"
              showIcon
              message="产品加载失败"
              description={error}
              action={<Button onClick={() => setReloadKey((value) => value + 1)}>重新加载</Button>}
            />
          ) : null}

          {loading ? (
            <div className="product-grid" aria-label="产品加载中">
              {Array.from({ length: 6 }, (_, index) => (
                <div className="product-skeleton" key={index}><Skeleton active /></div>
              ))}
            </div>
          ) : products.length ? (
            <>
              <div className="product-grid">
                {products.map((product) => (
                  <ProductCard key={product.id} product={product} onView={setSelectedProduct} />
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
            </>
          ) : (
            <Empty description="该类型暂时没有可展示的产品" />
          )}
        </section>

        <section className="service-strip" id="service">
          <div><strong>多家产品</strong><span>覆盖常见保障需求</span></div>
          <div><strong>信息清晰</strong><span>条款重点集中展示</span></div>
          <div><strong>顾问协助</strong><span>按预算和需求组合建议</span></div>
        </section>
      </main>

      <footer className="site-footer">
        保险产品信息仅供参考，具体保障责任以保险合同和实际投保页面为准。
        <a className="site-footer__admin" href="/admin/login">运营登录</a>
      </footer>

      <AuthModal
        open={authOpen}
        onCancel={() => {
          setAuthOpen(false);
          setConsultAfterLogin(false);
          setPendingApply(null);
          setPendingAsk(null);
        }}
        onSuccess={authenticated}
      />

      {/* 服务保障：把投保、理赔两条流程讲清楚，比一个只会滚到底部的锚点有用 */}
      <Modal
        open={serviceOpen}
        title="服务保障"
        footer={null}
        width={620}
        onCancel={() => setServiceOpen(false)}
        centered
      >
        <div className="service-modal">
          <section>
            <h3>投保流程</h3>
            <ol>
              <li>在商城挑选产品，按被保人年龄、性别、保额试算年保费</li>
              <li>核对保额与保障期间，勾选两项投保声明</li>
              <li>支付成功后即时生成保单，可在「我的保单」查看保单号与保障期间</li>
            </ol>
          </section>

          <section>
            <h3>理赔流程</h3>
            <ol>
              <li>在「我的保单」里选一张保障中的保单，点「申请理赔」</li>
              <li>系统按条款整理材料清单，填写事故经过与申请金额后提交</li>
              <li>审核与赔付由保险公司完成；进度可在「我的理赔」查看，也可以直接问智能顾问</li>
            </ol>
          </section>

          <section>
            <h3>服务承诺</h3>
            <ul>
              <li>条款可查：顾问回答会标注引用的条款来源</li>
              <li>价格可溯：每笔保费都能看到完整的计算过程</li>
              <li>进度可问：订单、保单、理赔都支持随时查询</li>
            </ul>
          </section>

          <p className="service-modal__note">
            以上流程以实际保险合同与保险公司要求为准。
          </p>
        </div>
      </Modal>

      <Modal
        open={selectedProduct !== null}
        title={selectedProduct?.name}
        footer={[
          <Button key="close" onClick={() => setSelectedProduct(null)}>关闭</Button>,
          <Button
            key="consult"
            onClick={() => { if (selectedProduct) consultProduct(selectedProduct); }}
          >
            咨询顾问
          </Button>,
          // 主操作改成「立即投保」：不咨询也可以直接买，顾问不再是唯一入口
          <Button
            key="apply"
            type="primary"
            onClick={() => { if (selectedProduct) applyProduct(selectedProduct); }}
          >
            立即投保
          </Button>,
        ]}
        onCancel={() => setSelectedProduct(null)}
        width={620}
      >
        {selectedProduct ? (
          <div className="product-detail">
            <p>{selectedProduct.description}</p>
            <dl>
              <div><dt>承保公司</dt><dd>{selectedProduct.insurer}</dd></div>
              <div><dt>保险类型</dt><dd>{CATEGORY_LABELS[selectedProduct.category]}</dd></div>
              <div><dt>适合人群</dt><dd>{selectedProduct.target_group}</dd></div>
              <div><dt>保费参考</dt><dd>¥{selectedProduct.min_premium.toLocaleString('zh-CN')} 起/年</dd></div>
            </dl>
            <h4>产品亮点</h4>
            <ul>{selectedProduct.highlights.map((item) => <li key={item}>{item}</li>)}</ul>
          </div>
        ) : null}
      </Modal>
    </div>
  );
}
