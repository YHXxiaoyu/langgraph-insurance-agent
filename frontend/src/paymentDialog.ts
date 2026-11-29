import { Modal } from 'antd';

import type { Payment } from './types';

/**
 * 模拟收银台。
 * <p>
 * 真实接入渠道后，这里应该改成跳转 payment.pay_url（微信/支付宝的收银台），
 * 而不是弹窗。现在用弹窗是因为 mock 渠道没有真实页面，
 * 但"用户确认付款"这个动作和真实流程是对应的。
 *
 * @returns true = 用户确认支付；false = 用户选择稍后支付
 */
export function confirmMockPayment(payment: Payment): Promise<boolean> {
  const amount = Number(payment.amount);
  const text = Number.isFinite(amount)
    ? amount.toLocaleString('zh-CN')
    : String(payment.amount ?? '—');

  return new Promise((resolve) => {
    Modal.confirm({
      title: '模拟收银台',
      content: `应付 ¥${text}，确认支付？`,
      okText: '确认支付',
      cancelText: '稍后支付',
      onOk: () => resolve(true),
      onCancel: () => resolve(false),
    });
  });
}
