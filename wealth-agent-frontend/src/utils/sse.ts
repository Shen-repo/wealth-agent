/** SSE 事件负载，字段与后端 ChatStreamEvent 保持一致。 */
export interface StreamEventPayload {
  type: 'delta' | 'done' | 'error'
  content: string
  sessionId: string
  refused: boolean
  trace: string[]
  elapsedMs: number
}

/**
 * 解析单个 SSE 帧：提取 event 名与 data 内容。
 *
 * <p>未声明 event 时按 SSE 规范回退为 message；多行 data 以换行拼接；
 * 注释行（以冒号开头）与 id/retry 等字段直接忽略。</p>
 *
 * @param frame 以空行分隔后的单帧文本
 * @returns 事件名与数据体
 */
export function parseSseFrame(frame: string): { event: string; data: string } {
  let event = 'message'
  const dataLines: string[] = []
  for (const line of frame.split('\n')) {
    if (line.startsWith('event:')) {
      event = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trimStart())
    }
  }
  return { event, data: dataLines.join('\n') }
}
