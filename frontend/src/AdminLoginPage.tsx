import { LockOutlined, SafetyCertificateOutlined, UserOutlined } from '@ant-design/icons';
import { Alert, Button, Form, Input, Tag } from 'antd';
import { useState } from 'react';

import { ApiError, adminLogin } from './api';
import { sessionOf } from './auth';
import type { AuthSession } from './types';

interface AdminLoginPageProps {
  onSuccess: (session: AuthSession) => void;
  onBack: () => void;
}

interface AdminFormValues {
  username: string;
  password: string;
}

/**
 * 运营登录页。
 * <p>
 * 和客户登录完全分开：后端 /admin/auth/login 只接受 operator，
 * 客户登录接口也会拒绝运营账号。登录成功后落在 /admin，不再经过商城。
 */
export function AdminLoginPage({ onSuccess, onBack }: AdminLoginPageProps) {
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(values: AdminFormValues) {
    setSubmitting(true);
    setError(null);
    try {
      onSuccess(sessionOf(await adminLogin(values.username.trim(), values.password)));
    } catch (reason) {
      setError(reason instanceof ApiError ? reason.message : '登录失败，请稍后重试');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="admin-login-page">
      <div className="admin-login-card">
        <div className="admin-login-brand">
          <span className="brand__mark"><SafetyCertificateOutlined /></span>
          <div>
            <strong>安心保 · 运营后台</strong>
            <small>仅供内部运营人员使用</small>
          </div>
          <Tag color="green">运营</Tag>
        </div>

        <Form<AdminFormValues> layout="vertical" onFinish={submit} requiredMark={false}>
          <Form.Item
            label="运营账号"
            name="username"
            rules={[{ required: true, message: '请输入运营账号' }]}
          >
            <Input prefix={<UserOutlined />} size="large" placeholder="运营账号" autoComplete="username" />
          </Form.Item>
          <Form.Item
            label="密码"
            name="password"
            rules={[{ required: true, message: '请输入密码' }]}
          >
            <Input.Password
              prefix={<LockOutlined />}
              size="large"
              placeholder="密码"
              autoComplete="current-password"
            />
          </Form.Item>

          {error ? (
            <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />
          ) : null}

          <Button type="primary" htmlType="submit" size="large" block loading={submitting}>
            登录运营后台
          </Button>
        </Form>

        <Button type="link" className="admin-login-back" onClick={onBack}>
          返回商城
        </Button>
      </div>
    </div>
  );
}
