import { LockOutlined, MailOutlined, UserOutlined } from '@ant-design/icons';
import { Alert, Form, Input, Modal } from 'antd';
import { useState } from 'react';

import { ApiError, login, register } from './api';
import { sessionOf } from './auth';
import type { AuthSession } from './types';

interface AuthModalProps {
  open: boolean;
  onCancel: () => void;
  onSuccess: (session: AuthSession) => void;
}

interface AuthFormValues {
  username: string;
  email?: string;
  password: string;
}

/** 登录 / 注册共用一套表单，注册只是多一个邮箱 */
type AuthMode = 'login' | 'register';

export function AuthModal({
  open,
  onCancel,
  onSuccess,
}: AuthModalProps) {
  const [mode, setMode] = useState<AuthMode>('login');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [form] = Form.useForm<AuthFormValues>();

  const isRegister = mode === 'register';

  async function submit(values: AuthFormValues) {
    setSubmitting(true);
    setError(null);
    try {
      // 注册接口成功后直接返回 token，所以注册完不用再登录一次
      const result = isRegister
        ? await register(
          values.username.trim(),
          (values.email ?? '').trim(),
          values.password,
        )
        : await login(values.username.trim(), values.password);
      onSuccess(sessionOf(result));
    } catch (reason) {
      setError(
        reason instanceof ApiError
          ? reason.message
          : `${isRegister ? '注册' : '登录'}失败，请稍后重试`,
      );
    } finally {
      setSubmitting(false);
    }
  }

  function switchMode(next: AuthMode) {
    setMode(next);
    setError(null);
    form.resetFields();
  }

  function close() {
    setError(null);
    form.resetFields();
    onCancel();
  }

  return (
    <Modal
      open={open}
      title={null}
      footer={null}
      width={420}
      onCancel={close}
      destroyOnHidden
      centered
    >
      <div className="auth-modal__header">
        <h2>欢迎来到安心保</h2>
        <p>
          {isRegister
            ? '注册后自动登录，可保存方案、保单和理赔记录'
            : '登录后可使用智能顾问服务'}
        </p>
      </div>
      <Form<AuthFormValues>
        form={form}
        layout="vertical"
        onFinish={submit}
        requiredMark={false}
      >
        <Form.Item
          label="用户名"
          name="username"
          rules={[
            { required: true, message: '请输入用户名' },
            { min: 3, max: 80, message: '用户名长度 3~80' },
          ]}
        >
          <Input
            prefix={<UserOutlined />}
            size="large"
            placeholder="3~80 个字符"
            autoComplete="username"
          />
        </Form.Item>

        {/* 邮箱只在注册时出现：登录不需要，少一个字段少一次输入 */}
        {isRegister ? (
          <Form.Item
            label="邮箱"
            name="email"
            rules={[
              { required: true, message: '请输入邮箱' },
              { type: 'email', message: '邮箱格式不正确' },
            ]}
          >
            <Input
              prefix={<MailOutlined />}
              size="large"
              placeholder="用于找回账号"
              autoComplete="email"
            />
          </Form.Item>
        ) : null}

        <Form.Item
          label="密码"
          name="password"
          rules={[
            { required: true, message: '请输入密码' },
            { min: 6, max: 64, message: '密码长度 6~64' },
          ]}
        >
          <Input.Password
            prefix={<LockOutlined />}
            size="large"
            placeholder="至少 6 位"
            autoComplete={isRegister ? 'new-password' : 'current-password'}
          />
        </Form.Item>

        {error ? (
          <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />
        ) : null}

        <button className="auth-submit" type="submit" disabled={submitting}>
          {submitting
            ? (isRegister ? '注册中…' : '登录中…')
            : (isRegister ? '注册并登录' : '登录')}
        </button>
      </Form>

      <button
        className="auth-switch"
        type="button"
        onClick={() => switchMode(isRegister ? 'login' : 'register')}
      >
        {isRegister ? '已有账号？去登录' : '还没有账号？立即注册'}
      </button>
    </Modal>
  );
}
