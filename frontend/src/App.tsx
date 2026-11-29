import { useEffect, useState } from 'react';

import { AdminLoginPage } from './AdminLoginPage';
import { AdminPage } from './AdminPage';
import { AdvisorPage } from './AdvisorPage';
import { ApplicationPage } from './ApplicationPage';
import { ClaimsPage } from './ClaimsPage';
import { clearSession, readSession, saveSession } from './auth';
import { HomePage } from './HomePage';
import { OrdersPage } from './OrdersPage';
import { PoliciesPage } from './PoliciesPage';
import type { AuthSession } from './types';

function navigate(path: string) {
  window.history.pushState({}, '', path);
  window.dispatchEvent(new PopStateEvent('popstate'));
}

function applyPath(target: { productId: string; planId: string; itemId: string }) {
  const params = new URLSearchParams({
    product_id: target.productId,
    plan_id: target.planId,
    item_id: target.itemId,
  });
  return `/apply?${params.toString()}`;
}

export default function App() {
  const [path, setPath] = useState(window.location.pathname);
  const [session, setSession] = useState<AuthSession | null>(() => readSession());

  useEffect(() => {
    const updatePath = () => setPath(window.location.pathname);
    window.addEventListener('popstate', updatePath);
    return () => window.removeEventListener('popstate', updatePath);
  }, []);

  function authenticated(nextSession: AuthSession) {
    saveSession(nextSession);
    setSession(nextSession);
  }

  function logout() {
    clearSession();
    setSession(null);
    if (
      path === '/advisor'
      || path === '/apply'
      || path === '/policies'
      || path === '/orders'
      || path === '/claims'
      || path === '/admin'
    ) {
      navigate('/');
    }
  }

  function sessionExpired() {
    clearSession();
    setSession(null);
    // 运营页面过期送回运营登录，不要落回客户首页
    navigate(path.startsWith('/admin') ? '/admin/login' : '/');
  }

  function adminLogout() {
    clearSession();
    setSession(null);
    navigate('/admin/login');
  }

  // 运营登录：和客户登录分开，成功后直接进审核台
  if (path === '/admin/login') {
    return (
      <AdminLoginPage
        onSuccess={(nextSession) => {
          saveSession(nextSession);
          setSession(nextSession);
          navigate('/admin');
        }}
        onBack={() => navigate('/')}
      />
    );
  }

  // 运营从首页进来时直接落到审核台：运营不属于客户体系，不展示商城
  if (path === '/' && session?.user.role === 'operator') {
    return (
      <AdminPage
        session={session}
        onLogout={adminLogout}
        onSessionExpired={sessionExpired}
      />
    );
  }

  if (path === '/advisor' && session) {
    return (
      <AdvisorPage
        session={session}
        onBack={() => navigate('/')}
        onSessionExpired={sessionExpired}
        onApplyProduct={(target) => navigate(applyPath(target))}
        onOpenPolicies={() => navigate('/policies')}
        // 从产品详情带过来的开场问题，顾问页会自动用它开一个新会话
        initialAsk={new URLSearchParams(window.location.search).get('ask')}
      />
    );
  }

  if (path === '/apply' && session) {
    return (
      <ApplicationPage
        session={session}
        onBack={() => navigate('/advisor')}
        onBackHome={() => navigate('/')}
        onSessionExpired={sessionExpired}
        onOpenPolicies={() => navigate('/policies')}
      />
    );
  }

  if (path === '/policies' && session) {
    return (
      <PoliciesPage
        session={session}
        onBack={() => navigate('/')}
        onSessionExpired={sessionExpired}
        onOpenOrders={() => navigate('/orders')}
        onOpenClaim={(policyId) => navigate(`/claims?policy_id=${encodeURIComponent(policyId)}`)}
      />
    );
  }

  if (path === '/claims' && session) {
    return (
      <ClaimsPage
        session={session}
        onBack={() => navigate('/')}
        onSessionExpired={sessionExpired}
        onOpenPolicies={() => navigate('/policies')}
      />
    );
  }

  if (path === '/orders' && session) {
    return (
      <OrdersPage
        session={session}
        onBack={() => navigate('/')}
        onSessionExpired={sessionExpired}
        onOpenPolicies={() => navigate('/policies')}
      />
    );
  }

  // 审核台只给运营角色用；普通用户即使手工输入 /admin，后端也会 403
  if (path === '/admin' && session && session.user.role === 'operator') {
    return (
      <AdminPage
        session={session}
        onLogout={adminLogout}
        onSessionExpired={sessionExpired}
      />
    );
  }

  return (
    <HomePage
      session={session}
      initialAuthOpen={
        path === '/advisor'
        || path === '/apply'
        || path === '/policies'
        || path === '/orders'
        || path === '/claims'
        || path === '/admin'
      }
      onAuthenticated={authenticated}
      onLogout={logout}
      onConsult={() => navigate('/advisor')}
      onConsultProduct={(prompt) => navigate(`/advisor?ask=${encodeURIComponent(prompt)}`)}
      // 产品详情点「立即投保」：不经过顾问，直接进投保页，只带 product_id
      onApplyProduct={(productId) => navigate(`/apply?product_id=${encodeURIComponent(productId)}`)}
      onOpenPolicies={() => navigate('/policies')}
      onOpenOrders={() => navigate('/orders')}
      onOpenClaims={() => navigate('/claims')}
    />
  );
}
