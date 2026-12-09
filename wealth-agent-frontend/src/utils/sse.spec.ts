import { describe, expect, it } from 'vitest'
import { parseSseFrame } from './sse'

describe('parseSseFrame', () => {
  it('解析事件名与单行数据', () => {
    const frame = 'event:delta\ndata:{"type":"delta"}'

    expect(parseSseFrame(frame)).toEqual({ event: 'delta', data: '{"type":"delta"}' })
  })

  it('缺少 event 字段时回退为 message', () => {
    expect(parseSseFrame('data:hello').event).toBe('message')
  })

  it('多行 data 以换行拼接', () => {
    expect(parseSseFrame('data:line1\ndata:line2').data).toBe('line1\nline2')
  })

  it('忽略注释行与 id 等非 data 字段', () => {
    const frame = ': keep-alive\nid: 1\nevent:done\ndata:{}'

    expect(parseSseFrame(frame)).toEqual({ event: 'done', data: '{}' })
  })

  it('去掉 data 值的前导空格', () => {
    expect(parseSseFrame('data:  hello').data).toBe('hello')
  })

  it('空帧返回默认事件名与空数据', () => {
    expect(parseSseFrame('')).toEqual({ event: 'message', data: '' })
  })
})
