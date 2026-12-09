import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { defineComponent, h } from 'vue'
import App from './App.vue'
import type { StreamEventPayload } from './utils/sse'

/** Element Plus 按钮替身：保留原生 click，便于触发 header 与推荐问题交互。 */
const ElButtonStub = defineComponent({
  name: 'ElButton',
  setup:
    (_, { slots }) =>
    () =>
      h('button', slots.default?.()),
})

/** Element Plus 图标替身：只渲染插槽，避免测试环境加载真实图标组件。 */
const ElIconStub = defineComponent({
  name: 'ElIcon',
  setup:
    (_, { slots }) =>
    () =>
      h('i', slots.default?.()),
})

/** Element Plus 标签替身：保留文案，供合规拦截标签断言。 */
const ElTagStub = defineComponent({
  name: 'ElTag',
  setup:
    (_, { slots }) =>
    () =>
      h('span', { class: 'el-tag' }, slots.default?.()),
})

/** Element Plus 输入框替身：用原生 textarea 承接 v-model 与 keydown 事件。 */
const ElInputStub = defineComponent({
  name: 'ElInput',
  props: {
    modelValue: { type: String, default: '' },
  },
  emits: ['update:modelValue', 'keydown'],
  setup:
    (props, { emit }) =>
    () =>
      h('textarea', {
        value: props.modelValue,
        onInput: (event: Event) => {
          emit('update:modelValue', (event.target as HTMLTextAreaElement).value)
        },
        onKeydown: (event: KeyboardEvent) => {
          emit('keydown', event)
        },
      }),
})

/** 推荐问题文案，与 App.vue 中的 suggestions 保持一致。 */
const FIRST_SUGGESTION = '广发沪深300ETF联接A的产品类型和跟踪标的是什么？'

/** 用替身组件挂载 App，隔离 Element Plus 组件库的渲染细节。 */
function mountApp(): VueWrapper {
  return mount(App, {
    global: {
      stubs: {
        'el-button': ElButtonStub,
        'el-icon': ElIconStub,
        'el-input': ElInputStub,
        'el-tag': ElTagStub,
      },
    },
  })
}

/** 构造一条 SSE 帧，字段与后端 ChatStreamEvent 对齐。 */
function sseFrame(
  type: StreamEventPayload['type'],
  content: string,
  extra: Partial<StreamEventPayload> = {},
): string {
  const payload: StreamEventPayload = {
    type,
    content,
    sessionId: 'session-abcdef',
    refused: false,
    trace: [],
    elapsedMs: 0,
    ...extra,
  }
  return `event:${type}\ndata:${JSON.stringify(payload)}\n\n`
}

/** 用预置帧构造 fetch 响应，按顺序逐帧返回后结束流。 */
function sseResponse(chunks: string[]): Response {
  const encoder = new TextEncoder()
  let index = 0
  const body = {
    getReader: () => ({
      read: async () => {
        if (index >= chunks.length) {
          return { done: true, value: undefined }
        }
        return { done: false, value: encoder.encode(chunks[index++]) }
      },
    }),
  }
  return { ok: true, status: 200, body } as unknown as Response
}

describe('App 对话组件', () => {
  const fetchMock = vi.fn()

  beforeEach(() => {
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('首次进入显示欢迎语与推荐问题', () => {
    const wrapper = mountApp()

    expect(wrapper.text()).toContain('你好，我是你的财富智能助手')
    expect(wrapper.findAll('.suggestion-chip')).toHaveLength(3)
  })

  it('点击推荐问题后发送请求并渲染流式回答与调用链', async () => {
    fetchMock.mockResolvedValue(
      sseResponse([
        sseFrame('delta', '沪深300'),
        sseFrame('delta', 'ETF 简介'),
        sseFrame('done', '', {
          trace: ['get_product_profile(product_name=沪深300ETF)'],
          elapsedMs: 1234,
        }),
      ]),
    )
    const wrapper = mountApp()

    await wrapper.findAll('.suggestion-chip')[0].trigger('click')
    await vi.waitFor(() => {
      expect(wrapper.find('.msg-row.assistant .md').text()).toContain('沪深300ETF 简介')
    })

    const init = fetchMock.mock.calls[0][1] as RequestInit
    expect(JSON.parse(init.body as string)).toEqual({ message: FIRST_SUGGESTION })
    expect(wrapper.text()).toContain('会话 session-')
    expect(wrapper.find('.trace-chip').text()).toContain('get_product_profile')
    expect(wrapper.find('.trace-ms').text()).toBe('1234ms')
  })

  it('按 Enter 发送消息，按 Shift+Enter 不发送', async () => {
    fetchMock.mockResolvedValue(sseResponse([sseFrame('done', '')]))
    const wrapper = mountApp()
    const textarea = wrapper.find('textarea')

    await textarea.setValue('你好')
    await textarea.trigger('keydown', { key: 'Enter', shiftKey: true })
    expect(fetchMock).not.toHaveBeenCalled()

    await textarea.trigger('keydown', { key: 'Enter' })
    await flushPromises()
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('收到 error 事件时展示错误话术并标记合规拦截', async () => {
    fetchMock.mockResolvedValue(
      sseResponse([sseFrame('error', '抱歉，服务暂时不可用，请稍后重试。')]),
    )
    const wrapper = mountApp()

    await wrapper.findAll('.suggestion-chip')[0].trigger('click')
    await vi.waitFor(() => {
      expect(wrapper.text()).toContain('抱歉，服务暂时不可用，请稍后重试。')
    })
    expect(wrapper.find('.bubble.refused').exists()).toBe(true)
    expect(wrapper.text()).toContain('合规拦截')
  })

  it('命中合规拒答时以 refused 状态展示', async () => {
    fetchMock.mockResolvedValue(
      sseResponse([
        sseFrame('delta', '该问题涉及收益承诺，不便回答。', { refused: true }),
        sseFrame('done', '', { refused: true }),
      ]),
    )
    const wrapper = mountApp()

    await wrapper.findAll('.suggestion-chip')[0].trigger('click')
    await vi.waitFor(() => {
      expect(wrapper.text()).toContain('该问题涉及收益承诺')
    })
    expect(wrapper.find('.bubble.refused').exists()).toBe(true)
    expect(wrapper.text()).toContain('合规拦截')
  })

  it('HTTP 非 2xx 时展示请求失败提示', async () => {
    fetchMock.mockResolvedValue({ ok: false, status: 500 } as unknown as Response)
    const wrapper = mountApp()

    await wrapper.findAll('.suggestion-chip')[0].trigger('click')
    await vi.waitFor(() => {
      expect(wrapper.text()).toContain('请求失败：HTTP 500')
    })
  })

  it('发送中忽略重复提交', async () => {
    fetchMock.mockResolvedValue({
      ok: true,
      status: 200,
      body: { getReader: () => ({ read: () => new Promise(() => {}) }) },
    } as unknown as Response)
    const wrapper = mountApp()
    const chips = wrapper.findAll('.suggestion-chip')

    await chips[0].trigger('click')
    await chips[1].trigger('click')
    await flushPromises()

    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('新会话清空消息、会话标识与输入内容', async () => {
    fetchMock.mockResolvedValue(sseResponse([sseFrame('done', '这是回答')]))
    const wrapper = mountApp()

    await wrapper.findAll('.suggestion-chip')[0].trigger('click')
    await vi.waitFor(() => {
      expect(wrapper.findAll('.msg-row')).toHaveLength(2)
    })
    const newSessionButton = wrapper
      .findAll('button')
      .find((button) => button.text().includes('新会话'))
    expect(newSessionButton).toBeTruthy()

    await newSessionButton?.trigger('click')

    expect(wrapper.findAll('.msg-row')).toHaveLength(0)
    expect(wrapper.find('.session-chip').exists()).toBe(false)
    expect(wrapper.text()).toContain('你好，我是你的财富智能助手')
  })
})
