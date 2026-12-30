/**
 * 后端接口封装：所有数据都来自真实后端 /api，不在前端做任何校验逻辑。
 */

async function parseErrorMessage(response) {
  try {
    const body = await response.json()
    if (body && body.message) {
      return body.message
    }
  } catch (e) {
    // 响应不是 JSON 时忽略，使用默认提示
  }
  if (response.status >= 500) {
    return `服务器开小差了（HTTP ${response.status}），请稍后重试`
  }
  return `请求失败（HTTP ${response.status}）`
}

async function request(url, options) {
  let response
  try {
    response = await fetch(url, options)
  } catch (e) {
    throw new Error('无法连接后端服务，请确认服务已启动后重试')
  }
  if (!response.ok) {
    throw new Error(await parseErrorMessage(response))
  }
  return response.json()
}

/** 上传 CSV 并获取校验结果 */
export function uploadCsv(file) {
  const form = new FormData()
  form.append('file', file)
  return request('/api/uploads', { method: 'POST', body: form })
}

/** 历史记录列表（后端已按时间倒序返回） */
export function fetchHistory() {
  return request('/api/history')
}

/** 历史记录详情（含逐条校验明细） */
export function fetchDetail(id) {
  return request(`/api/history/${id}`)
}

/** 结果下载地址：type 为 valid / invalid */
export function downloadUrl(id, type) {
  return `/api/history/${id}/download/${type}`
}

/** 将后端返回的 ISO 时间格式化为本地可读时间 */
export function formatTime(iso) {
  if (!iso) {
    return '—'
  }
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) {
    return iso
  }
  const pad = (n) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} `
    + `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}
