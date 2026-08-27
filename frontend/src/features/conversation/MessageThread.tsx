import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useInfiniteQuery, useQueryClient } from '@tanstack/react-query'
import { deleteMessage, editMessage, fetchHistory, sendMessage } from '../../api/messages'
import { subscribeToChannel } from '../../ws/stompClient'
import { useAuthStore } from '../../store/authStore'
import type { Message, MessageEvent as ChannelMessageEvent } from '../../types'
import { MessageBubble } from './MessageBubble'
import { MessageComposer } from './MessageComposer'

interface Props {
  channelId: string
}

function nextCursor(page: Message[]) {
  const last = page[page.length - 1]
  return last ? { cursorCreatedAt: last.createdAt, cursorId: last.id } : undefined
}

export function MessageThread({ channelId }: Props) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const userId = useAuthStore((state) => state.userId)
  const containerRef = useRef<HTMLDivElement>(null)
  const prevScrollHeightRef = useRef<number | null>(null)
  const [pendingMessages, setPendingMessages] = useState<Message[]>([])
  const queryKey = ['messages', channelId]

  const { data, isLoading, isError, fetchNextPage, hasNextPage, isFetchingNextPage } = useInfiniteQuery({
    queryKey,
    queryFn: ({ pageParam }) => fetchHistory(channelId, pageParam, 30),
    initialPageParam: undefined as ReturnType<typeof nextCursor>,
    getNextPageParam: (lastPage) => (lastPage.length === 30 ? nextCursor(lastPage) : undefined),
  })

  const pages = data?.pages ?? []
  const chronological = [...pages].flat().reverse()
  const allMessages = [...chronological, ...pendingMessages]

  useEffect(() => {
    setPendingMessages([])
  }, [channelId])

  useEffect(() => {
    return subscribeToChannel(channelId, (event: ChannelMessageEvent) => {
      if (event.type === 'DELETED') {
        queryClient.setQueryData(queryKey, (old: typeof data) =>
          old
            ? { ...old, pages: old.pages.map((page) => page.filter((m) => m.id !== event.messageId)) }
            : old,
        )
        return
      }
      if (!event.message) {
        return
      }
      const incoming = event.message
      queryClient.setQueryData(queryKey, (old: typeof data) => {
        if (!old) {
          return old
        }
        const alreadyPresent = old.pages.some((page) => page.some((m) => m.id === incoming.id))
        if (alreadyPresent) {
          return {
            ...old,
            pages: old.pages.map((page) => page.map((m) => (m.id === incoming.id ? incoming : m))),
          }
        }
        if (event.type === 'SENT') {
          const [first, ...rest] = old.pages
          return { ...old, pages: [[incoming, ...(first ?? [])], ...rest] }
        }
        return old
      })
      setPendingMessages((prev) =>
        prev.filter(
          (pending) => !(pending.senderId === incoming.senderId && pending.content === incoming.content),
        ),
      )
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [channelId, queryClient])

  useLayoutEffect(() => {
    if (prevScrollHeightRef.current != null && containerRef.current) {
      const newHeight = containerRef.current.scrollHeight
      containerRef.current.scrollTop = newHeight - prevScrollHeightRef.current
      prevScrollHeightRef.current = null
    }
  }, [pages.length])

  useEffect(() => {
    if (containerRef.current && !isFetchingNextPage) {
      containerRef.current.scrollTop = containerRef.current.scrollHeight
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [channelId, isLoading])

  function handleLoadOlder() {
    if (containerRef.current) {
      prevScrollHeightRef.current = containerRef.current.scrollHeight
    }
    fetchNextPage()
  }

  async function handleSend(content: string) {
    if (!userId) {
      return
    }
    const tempId = `temp-${Date.now()}`
    const optimistic: Message = {
      id: tempId,
      channelId,
      senderId: userId,
      senderName: t('thread.send'),
      content,
      status: 'pending',
      createdAt: new Date().toISOString(),
    }
    setPendingMessages((prev) => [...prev, optimistic])
    try {
      await sendMessage(channelId, content)
      setPendingMessages((prev) => prev.filter((m) => m.id !== tempId))
    } catch {
      setPendingMessages((prev) => prev.map((m) => (m.id === tempId ? { ...m, status: 'failed' } : m)))
    }
  }

  function handleRetry(message: Message) {
    setPendingMessages((prev) => prev.filter((m) => m.id !== message.id));
    handleSend(message.content)
  }

  async function handleEdit(messageId: string, content: string) {
    await editMessage(channelId, messageId, content)
  }

  async function handleDelete(messageId: string) {
    await deleteMessage(channelId, messageId)
  }

  return (
    <section className="message-thread">
      <div className="message-list" ref={containerRef}>
        {isLoading && <p className="hint">{t('thread.loading')}</p>}
        {isError && <p className="hint error">{t('thread.error')}</p>}
        {!isLoading && !isError && allMessages.length === 0 && (
          <p className="hint">{t('thread.empty')}</p>
        )}

        {hasNextPage && !isLoading && (
          <button className="load-older" onClick={handleLoadOlder} disabled={isFetchingNextPage}>
            {t('thread.loadOlder')}
          </button>
        )}

        {allMessages.map((message) => (
          <MessageBubble
            key={message.id}
            message={message}
            isOwn={message.senderId === userId}
            onEdit={handleEdit}
            onDelete={handleDelete}
            onRetry={handleRetry}
          />
        ))}
      </div>

      <MessageComposer onSend={handleSend} />
    </section>
  )
}
