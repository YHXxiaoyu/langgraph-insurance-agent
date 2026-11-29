import { BellOutlined } from '@ant-design/icons';
import { Badge, Button, Drawer, Empty, Pagination, Spin } from 'antd';
import { useEffect, useState } from 'react';

import {
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  notificationUnreadCount,
} from './api';
import type { Notification } from './types';

const PAGE_SIZE = 8;

/**
 * 顶栏消息铃铛。
 * <p>
 * 未读数量每 60 秒拉一次；打开抽屉时拉当前页列表。
 * 点击一条就标记已读并本地减一，不重新拉整页。
 */
export function NotificationBell() {
  const [unread, setUnread] = useState(0);
  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<Notification[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let alive = true;
    const load = () => {
      notificationUnreadCount()
        .then((result) => {
          if (alive) setUnread(result.count);
        })
        .catch(() => {
          // 未登录或网络抖动都不应该影响页面本身
        });
    };
    load();
    const timer = window.setInterval(load, 60_000);
    return () => {
      alive = false;
      window.clearInterval(timer);
    };
  }, []);

  useEffect(() => {
    if (!open) return;
    let alive = true;
    setLoading(true);
    setError(null);
    listNotifications(page, PAGE_SIZE)
      .then((result) => {
        if (!alive) return;
        setItems(result.items);
        setTotal(result.total);
      })
      .catch(() => {
        if (alive) setError('消息加载失败，请稍后重试');
      })
      .finally(() => {
        if (alive) setLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [open, page]);

  async function readOne(item: Notification) {
    if (item.read) return;
    try {
      await markNotificationRead(item.id);
      setItems((current) => current.map((x) => (x.id === item.id ? { ...x, read: true } : x)));
      setUnread((value) => Math.max(0, value - 1));
    } catch {
      // 标记失败不影响阅读，下次打开会重新同步
    }
  }

  async function readAll() {
    try {
      await markAllNotificationsRead();
      setItems((current) => current.map((x) => ({ ...x, read: true })));
      setUnread(0);
    } catch {
      // 同上
    }
  }

  return (
    <>
      <Badge count={unread} size="small" offset={[-2, 4]}>
        <Button
          type="text"
          icon={<BellOutlined />}
          aria-label="消息"
          onClick={() => {
            setOpen(true);
            setPage(1);
          }}
        />
      </Badge>
      <Drawer
        title="消息"
        open={open}
        onClose={() => setOpen(false)}
        width={380}
        extra={
          <Button size="small" disabled={unread === 0} onClick={() => void readAll()}>
            全部已读
          </Button>
        }
      >
        {loading ? <Spin /> : null}
        {error ? <div className="notification-note">{error}</div> : null}
        {!loading && !error && items.length === 0 ? (
          <Empty description="还没有消息" />
        ) : null}

        <div className="notification-list">
          {items.map((item) => (
            <div
              key={item.id}
              className={`notification-item${item.read ? '' : ' is-unread'}`}
              onClick={() => void readOne(item)}
            >
              <div className="notification-item__head">
                <strong>{item.title || '通知'}</strong>
                <span>{dateTimeText(item.created_at)}</span>
              </div>
              <p>{item.content}</p>
            </div>
          ))}
        </div>

        {total > PAGE_SIZE ? (
          <Pagination
            className="notification-pagination"
            current={page}
            pageSize={PAGE_SIZE}
            total={total}
            showSizeChanger={false}
            onChange={setPage}
          />
        ) : null}
      </Drawer>
    </>
  );
}

/** 2026-11-29 16:30 */
function dateTimeText(value: unknown): string {
  const text = value === null || value === undefined ? '' : String(value);
  return text ? text.replace('T', ' ').slice(0, 16) : '—';
}
