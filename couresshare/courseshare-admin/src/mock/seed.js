// 管理端初始数据 · 与用户端（小程序 courseshare）逐字段对齐。
//
// 对齐来源（全部取自用户端源码，不臆造字段）：
//   · 学院清单  → config/colleges.js 的 DEFAULT_COLLEGES（河南农业大学 23 个学院）
//   · 课程目录  → data/mockCourses.js 的 10 门真实课程（_id 形如 course-1002163）
//   · 资料记录  → services/materialTransactions.js 的 buildUploadedMaterial
//   · 用户记录  → cloudfunctions/admin/userAdmin.js 的 toSafeUser
//   · 管理员    → cloudfunctions/admin/adminAuth.js 的 toSafeAdmin
//   · 公告      → cloudfunctions/admin/index.js 的 actionPublishNotice
//   · 举报      → cloudfunctions/reportContent/reportCore.js 的 buildReportDoc
//   · 语录      → cloudfunctions/admin/quoteStore.js 的 createQuote
//   · 语录设置  → cloudfunctions/admin/quoteDomain.js 的 SETTINGS_ID / DEFAULT_INTERVAL_SECONDS
//   · 全局快照  → services/mockDatabase.js 的 createEmptySnapshot（version 4）
//
// 时间一律用 ISO 字符串（用户端统一 new Date().toISOString()），不用「YYYY-MM-DD HH:mm」。

export const SNAPSHOT_VERSION = 4
export const SNAPSHOT_DOC_ID = 'global'

// 用户端云端各集合在本地 mock 里的存储键（与用户端 mock 的 courseshare:mock-db 同名）
export const LS = {
  snapshot: 'courseshare:mock-db',
  admins: 'courseshare:admins',
  users: 'courseshare:users',
  notices: 'courseshare:notices',
  reports: 'courseshare:reports',
  quotes: 'courseshare:quotes',
  quoteSettings: 'courseshare:quote-settings',
  adminToken: 'courseshare:admin-token',
  adminId: 'courseshare:admin-id'
}

// ─── 学院（config/colleges.js） ───

export const DEFAULT_COLLEGES = [
  '农学院',
  '林学院',
  '风景园林学院',
  '艺术与设计学院',
  '动物医学院',
  '动物科技学院',
  '机电工程学院',
  '经济与管理学院',
  '烟草学院',
  '植物保护学院',
  '园艺学院',
  '人工智能学院',
  '软件学院',
  '生命科学学院',
  '食品科学技术学院',
  '资源与环境学院',
  '文法学院',
  '马克思主义学院',
  '化学与材料学院',
  '外国语学院',
  '体育学院',
  '国际教育学院',
  '马尔凯理工学院'
]

// ─── 课程（data/mockCourses.js 原样搬过来，字段形状完全一致） ───

const SEED_TS = '2025-09-09T00:00:00.000Z' // 2025-09-08 占位，与用户端 SEED_TS 同一天

function makeCourse({ code, name, teacher, credits, semester, coverTheme, coverLabel, description, tags }) {
  return {
    _id: `course-${code}`,
    name,
    teacher,
    credits,
    semester,
    dept: '软件学院',
    coverTheme,
    coverLabel,
    materialCount: 0,
    downloads: 0,
    hasMaterials: false,
    teacherGuide: '',
    description,
    tags,
    creator: { openid: 'seed', name: '课享' },
    createdAt: SEED_TS,
    source: 'school-import',
    status: 'active',
    claimStatus: 'unclaimed',
    claimedBy: null
  }
}

export const SEED_COURSES = [
  makeCourse({
    code: '1002163', name: '机器学习', teacher: '尚聪鹤', credits: 2, semester: '2026-2027 秋',
    coverTheme: 'violet', coverLabel: '机',
    description: '机器学习基础理论与方法，含监督/无监督学习、模型评估与工程实践。', tags: ['选修']
  }),
  makeCourse({
    code: '1002162', name: '云计算(1)', teacher: '李桔明', credits: 2, semester: '2026-2027 秋',
    coverTheme: 'blue', coverLabel: '云',
    description: '云计算基本概念、服务模型与主流平台实践入门。', tags: ['选修']
  }),
  makeCourse({
    code: '9906021', name: '舞台人生：走进戏剧艺术', teacher: '网络教师', credits: 1.5, semester: '2026-2027 秋',
    coverTheme: 'rose', coverLabel: '戏',
    description: '通过经典戏剧作品理解舞台艺术与人文素养。', tags: ['公选']
  }),
  makeCourse({
    code: '10021024h', name: '数据库系统原理', teacher: '张田田', credits: 3.5, semester: '2026-2027 秋',
    coverTheme: 'indigo', coverLabel: '数',
    description: '关系模型、SQL、事务处理与数据库设计核心原理。', tags: ['必修']
  }),
  makeCourse({
    code: '10021085', name: '网络编程技术', teacher: '朱双龙', credits: 3, semester: '2026-2027 秋',
    coverTheme: 'cyan', coverLabel: '网',
    description: 'Socket 编程、HTTP 协议与高并发网络服务开发。', tags: ['必修']
  }),
  makeCourse({
    code: '10021086', name: '软件工程导论', teacher: '赵博文', credits: 2.5, semester: '2026-2027 秋',
    coverTheme: 'green', coverLabel: '软',
    description: '软件开发过程、需求分析与项目管理基础。', tags: ['必修']
  }),
  makeCourse({
    code: '10021332h', name: '面向对象方法学与设计模式', teacher: '王登高', credits: 2.5, semester: '2026-2027 秋',
    coverTheme: 'teal', coverLabel: '对',
    description: '面向对象分析与设计、经典设计模式及其工程应用。', tags: ['必修']
  }),
  makeCourse({
    code: '1002164', name: '移动应用系统开发', teacher: '彭可可', credits: 2, semester: '2026-2027 秋',
    coverTheme: 'orange', coverLabel: '移',
    description: '移动端应用架构与跨平台开发实践。', tags: ['选修']
  }),
  makeCourse({
    code: '21002012e', name: '形势与政策V', teacher: '孙梅', credits: 0, semester: '2026-2027 秋',
    coverTheme: 'slate', coverLabel: '形',
    description: '当前时事政策与思想政治教育专题。', tags: ['必修', '公共课']
  }),
  makeCourse({
    code: '21002019', name: '习近平新时代中国特色社会主义思想概论', teacher: '田迪', credits: 3, semester: '2026-2027 秋',
    coverTheme: 'amber', coverLabel: '习',
    description: '系统阐述习近平新时代中国特色社会主义思想。', tags: ['必修', '公共课']
  })
]

// ─── 全局快照（services/mockDatabase.js 的 createEmptySnapshot + 种子课程） ───

export function createEmptySnapshot() {
  return {
    version: SNAPSHOT_VERSION,
    revision: 0,
    materials: [],
    materialDownloadOverrides: {},
    downloadLogs: [],
    discussions: [],
    discussionReplies: [],
    exams: [],
    favorites: [],
    courses: SEED_COURSES.map((c) => ({ ...c })),
    colleges: [], // 空 = 使用 DEFAULT_COLLEGES；管理员改过才写入（用户端同语义）
    updatedAt: ''
  }
}

// ─── 管理员（cloudfunctions/admin/adminAuth.js 的 toSafeAdmin 字段） ───
//
// 真实实现把 scrypt 哈希存在 admins 集合里且绝不外泄；浏览器里没有 scrypt，
// 所以密码单独放在 DEMO_ADMIN_PASSWORDS（模拟「密码存储」），
// toSafeAdmin 只暴露下面这些非敏感字段。

export const SEED_ADMINS = [
  {
    _id: 'admin-demo0001',
    username: 'admin',
    role: 'superadmin',
    createdAt: '2026-03-01T01:12:00.000Z',
    updatedAt: '2026-03-01T01:12:00.000Z',
    createdBy: 'bootstrap',
    lastLoginAt: '2026-10-10T00:30:00.000Z'
  }
]

// 仅演示用：真实环境的密码以 scrypt 哈希存于服务端，永不下发前端。
export const DEMO_ADMIN_PASSWORDS = { admin: 'admin1234' }

// ─── 用户（userAdmin.js 的 toSafeUser 字段 + teacherPending） ───

function makeUser({
  openid, name, role = 'student', studentId = '', college = '',
  verifiedSchool = false, teacherCertified = false, teacherPending = false,
  realName = '', banned = false, bannedReason = '', createdAt
}) {
  return {
    _id: openid,
    openid,
    name,
    avatar: '',
    role,
    studentId,
    college,
    verifiedSchool,
    teacherCertified,
    teacherPending,
    realName,
    banned,
    bannedReason,
    bannedAt: '',
    unbannedAt: '',
    createdAt
  }
}

const TEACHER_TS = '2026-09-08T02:00:00.000Z'

export const SEED_USERS = [
  // 课程目录里的 10 位任课教师（data/mockTeachers.js）
  makeUser({ openid: 'teacher_001', name: '尚聪鹤', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021001', verifiedSchool: true, realName: '尚聪鹤', createdAt: TEACHER_TS }),
  makeUser({ openid: 'teacher_002', name: '李桔明', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021002', verifiedSchool: true, realName: '李桔明', createdAt: TEACHER_TS }),
  makeUser({ openid: 'teacher_003', name: '网络教师', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021003', verifiedSchool: true, realName: '网络教师', createdAt: TEACHER_TS }),
  makeUser({ openid: 'teacher_004', name: '张田田', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021004', verifiedSchool: true, realName: '张田田', createdAt: TEACHER_TS }),
  makeUser({ openid: 'teacher_005', name: '朱双龙', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021005', verifiedSchool: true, realName: '朱双龙', createdAt: TEACHER_TS }),
  makeUser({ openid: 'teacher_006', name: '赵博文', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021006', verifiedSchool: true, realName: '赵博文', createdAt: TEACHER_TS }),
  makeUser({ openid: 'teacher_007', name: '王登高', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021007', verifiedSchool: true, realName: '王登高', createdAt: TEACHER_TS }),
  makeUser({ openid: 'teacher_008', name: '彭可可', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021008', verifiedSchool: true, realName: '彭可可', createdAt: TEACHER_TS }),
  makeUser({ openid: 'teacher_009', name: '孙梅', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021009', verifiedSchool: true, realName: '孙梅', createdAt: TEACHER_TS }),
  makeUser({ openid: 'teacher_010', name: '田迪', role: 'teacher', teacherCertified: true, college: '软件学院', studentId: 'T2021010', verifiedSchool: true, realName: '田迪', createdAt: TEACHER_TS }),

  // 待审批的教师认证申请（教师审批页的数据源）
  makeUser({
    openid: 'student_2021001', name: '林书航', role: 'student', realName: '林书航',
    studentId: '2021310101', college: '软件学院', verifiedSchool: true, teacherPending: true,
    createdAt: '2026-10-08T06:02:00.000Z'
  }),
  makeUser({
    openid: 'student_2021002', name: '苏曼', role: 'student', realName: '苏曼',
    studentId: '2021310205', college: '外国语学院', verifiedSchool: true, teacherPending: true,
    createdAt: '2026-10-09T02:21:00.000Z'
  }),
  makeUser({
    openid: 'student_2021003', name: '陈嘉树', role: 'student', realName: '陈嘉树',
    studentId: '2021310333', college: '人工智能学院', verifiedSchool: false, teacherPending: true,
    createdAt: '2026-10-09T11:48:00.000Z'
  }),

  // 普通学生（用户管理页的数据源）
  makeUser({ openid: 'student_2021004', name: '王同学', studentId: '2021310444', college: '软件学院', verifiedSchool: true, createdAt: '2026-09-12T03:20:00.000Z' }),
  makeUser({ openid: 'student_2021005', name: '赵敏', studentId: '2021310555', college: '经济与管理学院', verifiedSchool: true, createdAt: '2026-09-15T07:41:00.000Z' }),
  makeUser({
    openid: 'student_2021006', name: '周立平', studentId: '2021310666', college: '文法学院',
    verifiedSchool: true, banned: true, bannedReason: '多次上传违规资源',
    bannedAt: '2026-09-26T01:10:00.000Z', createdAt: '2026-09-10T05:00:00.000Z'
  })
]

// ─── 资料（services/materialTransactions.js 的 buildUploadedMaterial 字段） ───
//
// 用户端内测期种子资料为空（data/mockMaterials.js 明确清空，等同学真实上传）。
// 管理端需要一个可治理的样本，因此保留这几条；字段形状与真实上传结果完全一致。

function makeMaterial({ id, courseCode, uploaderOpenid, uploaderName, title, category, intro, originalName, fileType, fileSize, fileSizeBytes, status = 'approved', downloads = 0, createdAt, takenDown }) {
  return {
    _id: id,
    courseId: `course-${courseCode}`,
    courseName: SEED_COURSES.find((c) => c._id === `course-${courseCode}`)?.name || '未知课程',
    uploaderId: uploaderOpenid,
    uploaderName,
    title,
    category,
    intro,
    originalName,
    fileType,
    fileSize,
    fileSizeBytes,
    fileUrl: `cloud://demo.${id}/${originalName}`,
    storageMode: 'cloud',
    downloads,
    status,
    teacherRecommended: false,
    createdAt,
    ...(takenDown || {})
  }
}

export const SEED_MATERIALS = [
  makeMaterial({
    id: 'material-1001', courseCode: '10021024h', uploaderOpenid: 'student_2021001', uploaderName: '林书航',
    title: '数据库系统原理 期末复习提纲', category: '课件', intro: '覆盖关系模型、SQL 与事务三章的复习要点。',
    originalName: '数据库复习提纲.pdf', fileType: 'pdf', fileSize: '2.3 MB', fileSizeBytes: 2411725,
    downloads: 318, createdAt: '2026-09-20T03:00:00.000Z'
  }),
  makeMaterial({
    id: 'material-1002', courseCode: '10021085', uploaderOpenid: 'student_2021002', uploaderName: '苏曼',
    title: '网络编程 Socket 实验报告参考', category: '作业', intro: '含 TCP/UDP 两个实验的完整报告结构。',
    originalName: 'socket实验报告.docx', fileType: 'docx', fileSize: '4.9 MB', fileSizeBytes: 5138022,
    downloads: 142, createdAt: '2026-09-22T07:30:00.000Z'
  }),
  makeMaterial({
    id: 'material-1003', courseCode: '1002163', uploaderOpenid: 'student_2021004', uploaderName: '王同学',
    title: '机器学习往年试题（含参考答案）', category: '试卷', intro: '',
    originalName: '机器学习试题.zip', fileType: 'zip', fileSize: '8.5 MB', fileSizeBytes: 8912896,
    status: 'takenDown', downloads: 67, createdAt: '2026-09-25T01:10:00.000Z',
    takenDown: {
      takenDownBy: 'admin-demo0001',
      takenDownAt: '2026-09-26T00:20:00.000Z',
      takenDownReason: '疑似包含未经授权的考试答案',
      updatedAt: '2026-09-26T00:20:00.000Z'
    }
  }),
  makeMaterial({
    id: 'material-1004', courseCode: '10021332h', uploaderOpenid: 'student_2021005', uploaderName: '赵敏',
    title: '设计模式课程笔记（23 种全）', category: '其他', intro: '按创建型/结构型/行为型分类整理。',
    originalName: '设计模式笔记.pdf', fileType: 'pdf', fileSize: '1.3 MB', fileSizeBytes: 1363149,
    downloads: 89, createdAt: '2026-10-01T12:05:00.000Z'
  })
]

// ─── 举报（cloudfunctions/reportContent/reportCore.js 的 buildReportDoc） ───
//
// 用户端 TARGET_TYPES 目前只开放 'material'，因此这里不造讨论类举报。

export const SEED_REPORTS = [
  {
    _id: 'report-2001',
    targetType: 'material',
    targetId: 'material-1003',
    targetTitle: '机器学习往年试题（含参考答案）',
    reason: '疑似包含未经授权的考试答案',
    reporterOpenid: 'student_2021001',
    status: 'pending',
    resolvedAction: '',
    resolvedBy: '',
    resolvedAt: '',
    resolveNote: '',
    createdAt: '2026-09-26T00:14:00.000Z'
  },
  {
    _id: 'report-2002',
    targetType: 'material',
    targetId: 'material-1002',
    targetTitle: '网络编程 Socket 实验报告参考',
    reason: '内容与标题不符，疑似上传了无关文件',
    reporterOpenid: 'student_2021005',
    status: 'pending',
    resolvedAction: '',
    resolvedBy: '',
    resolvedAt: '',
    resolveNote: '',
    createdAt: '2026-09-28T14:41:00.000Z'
  }
]

// ─── 公告（actionPublishNotice 的文档字段） ───

export const SEED_NOTICES = [
  {
    _id: 'notice-3001',
    title: '资料上传规范更新',
    content: '即日起上传资料需标注课程与教师，禁止上传含答案的试卷。',
    pinned: true,
    active: true,
    createdBy: 'admin-demo0001',
    createdAt: '2026-10-05T02:00:00.000Z',
    updatedAt: '2026-10-05T02:00:00.000Z'
  },
  {
    _id: 'notice-3002',
    title: '服务器维护通知',
    content: '10 月 12 日凌晨将进行例行维护，预计 30 分钟，期间资料下载可能短暂不可用。',
    pinned: false,
    active: true,
    createdBy: 'admin-demo0001',
    createdAt: '2026-10-09T10:00:00.000Z',
    updatedAt: '2026-10-09T10:00:00.000Z'
  }
]

// ─── 语录（quoteStore.createQuote 的文档字段） ───

export const SEED_QUOTES = [
  {
    _id: 'quote-0001', text: '学而不思则罔，思而不学则殆。', attribution: '《论语》',
    enabled: true, deleted: false, sortOrder: 0,
    createdBy: 'admin-demo0001', createdAt: '2026-04-01T01:00:00.000Z',
    updatedBy: 'admin-demo0001', updatedAt: '2026-04-01T01:00:00.000Z',
    deletedBy: '', deletedAt: '', createIdempotencyKey: 'seed-0001'
  },
  {
    _id: 'quote-0002', text: '教育不是注满一桶水，而是点燃一把火。', attribution: '叶芝',
    enabled: true, deleted: false, sortOrder: 1,
    createdBy: 'admin-demo0001', createdAt: '2026-04-01T01:05:00.000Z',
    updatedBy: 'admin-demo0001', updatedAt: '2026-04-01T01:05:00.000Z',
    deletedBy: '', deletedAt: '', createIdempotencyKey: 'seed-0002'
  },
  {
    _id: 'quote-0003', text: '书山有路勤为径，学海无涯苦作舟。', attribution: '韩愈',
    enabled: false, deleted: false, sortOrder: 2,
    createdBy: 'admin-demo0001', createdAt: '2026-04-01T01:10:00.000Z',
    updatedBy: 'admin-demo0001', updatedAt: '2026-04-01T01:10:00.000Z',
    deletedBy: '', deletedAt: '', createIdempotencyKey: 'seed-0003'
  }
]

// ─── 语录展示设置（quoteDomain.SETTINGS_ID / DEFAULT_INTERVAL_SECONDS） ───

export const SEED_QUOTE_SETTINGS = {
  _id: 'home',
  enabled: true,
  intervalSeconds: 12,
  anchorAt: '2026-04-01T01:00:00.000Z',
  version: 3,
  updatedBy: 'admin-demo0001',
  updatedAt: '2026-04-01T01:00:00.000Z'
}

// ─── 约束常量（与用户端各处校验保持一致） ───

export const LIMITS = {
  username: /^[a-z0-9_.-]{3,32}$/, // adminAuth.USERNAME_RE
  minPasswordLen: 8,               // adminAuth.MIN_PASSWORD_LEN
  reasonMax: 200,                  // userAdmin.REASON_MAX / reportCore.REASON_MAX
  noticeTitleMax: 60,              // actionPublishNotice
  noticeContentMax: 1000,
  courseNameMin: 2, courseNameMax: 40, courseTeacherMax: 20, courseDescMax: 200,
  collegeNameMax: 30, collegeMaxCount: 100,
  quoteTextMax: 80, quoteAttributionMax: 40,
  quoteIntervalMin: 8, quoteIntervalMax: 60,
  reportTitleMax: 120,
  materialTitleMax: 50
}
