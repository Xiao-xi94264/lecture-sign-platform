import request from './request'

/**
 * 智能问数（NL2SQL Agent）。
 *
 * 只有两个接口，和后台 controller 一一对应：
 *   - capabilities 拿示例问题和当前引擎（规则 / 大模型）
 *   - ask 提问，返回 SQL、守卫结论、结果行和结论
 */
export function askData(question) {
  return request.post('/ai/ask', { question })
}

export function getAiCapabilities() {
  return request.get('/ai/capabilities')
}
