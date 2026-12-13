// 教师认证（开发体验分支）：网页版无云端学校身份，故默认走「本地体验」分支。
// 提供一组预设教师身份，用于切换教师视角验证教师端页面与课程归属。
export const PRESET_TEACHERS = [
  {
    id: 't-001',
    name: '张秉文',
    openid: 'openid-teacher-001',
    avatar: '',
    courses: ['数据结构', '算法设计与分析']
  },
  {
    id: 't-002',
    name: '李知微',
    openid: 'openid-teacher-002',
    avatar: '',
    courses: ['高等数学', '线性代数']
  },
  {
    id: 't-003',
    name: '王景行',
    openid: 'openid-teacher-003',
    avatar: '',
    courses: ['大学英语', '学术写作']
  }
]

export function getPresetTeacherById(id) {
  return PRESET_TEACHERS.find((t) => t.id === id) || null
}
