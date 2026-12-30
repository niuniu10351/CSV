/**
 * 后端接口封装：所有数据都来自真实后端 /api，不在前端做任何校验逻辑。
 */

/**
 * 从失败响应中提取用户可读的错误文案。
 * 后端约定：非 2xx 响应体为 {"message": "..."}，直接透传给用户；
 * 响应不是 JSON（如网关错误页）时按状态码给默认提示。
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

/**
 * 统一的 fetch 封装：网络异常、非 2xx 都抛出带中文 message 的 Error，
 * 调用方只需 catch(e) 并把 e.message 展示给用户。
 */
async function request(url, options) {
  let response
  try {
    response = await fetch(url, options)
  } catch (e) {
    // 后端未启动、端口不可达等网络层错误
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

/**
 * 结果下载地址：type 为 valid / invalid。
 * 由 <a href> 直接请求，后端返回 Content-Disposition: attachment 与 text/csv 完成下载，
 * 因此刚上传的结果与历史记录都能用同一个地址重新下载。
 */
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
