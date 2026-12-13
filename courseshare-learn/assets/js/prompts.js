/**
 * 提示词层：三阶段生成，每阶段只问一件事。
 * 约定：模型只输出 JSON，不带解释、不带代码块。
 */

const OUTPUT_RULE = `输出要求（必须遵守）：
- 只输出一个 JSON 对象，不要 markdown 代码块，不要任何解释、前言或后记
- 所有字段用中文填写，术语可保留英文
- 没有资料依据的内容不要编造；cite 的 snippet 必须摘自课程资料原文，没有依据就省略 cite 字段`;

export function outlinePrompt({ title, courseId }) {
  return `你是课享的学习设计助手。请依据课程资料，为「${title}」设计一份学习页大纲。
${courseId ? `本轮课程范围：courseId=${courseId}，只使用该课程的资料。` : '本轮课程范围：全部课程。'}

设计要求：
1. 4 到 6 个小节，按认知顺序排列：概念是什么 → 怎么运作 → 具体例子 → 常见错误
2. 每个小节标题不超过 16 字，一句学习目标不超过 30 字
3. 小节之间不重复，不写"总结""参考资料"这类空节

${OUTPUT_RULE}

JSON 结构：
{"meta":{"title":"${title}","subject":"学科名","source":"引用的资料名"},"outline":[{"id":"s1","title":"小节标题","goal":"一句学习目标"}]}`;
}

export function sectionPrompt({ sectionTitle, goal, packTitle }) {
  return `你在为「${packTitle}」撰写学习页的其中一节：「${sectionTitle}」。
本节的学习目标：${goal || '帮助读者真正理解这一节的核心内容'}。

请先检索课程资料，再写 3 到 5 个知识卡片。可用类型只有：
- definition：核心概念，一句话讲清是什么
- analogy：生活化类比，帮读者建立直觉
- example：具体例子，带数字或步骤
- steps：操作或推导步骤，3 到 5 步
- compare：两者对比，2 到 3 列、2 到 4 行
- pitfall：常见错误与后果
- quote：资料原文摘录

写作要求：
1. 卡片之间不重复，definition 只出现一次
2. 文字口语化，避免"综上所述""值得注意的是"这类填充句
3. 每张卡片尽量带 cite，snippet 必须是资料原文片段

${OUTPUT_RULE}

JSON 结构：
{"blocks":[{"type":"definition","title":"小标题","text":"正文","cite":{"doc":"资料名","snippet":"原文片段"}},{"type":"steps","title":"步骤标题","items":["第一步","第二步"],"cite":{"doc":"资料名","snippet":"原文片段"}},{"type":"compare","title":"对比标题","columns":["维度","A","B"],"rows":[["定义","...","..."]]}]}`;
}

export function quizPrompt({ sectionTitle, count = 2 }) {
  return `请根据「${sectionTitle}」这一节的内容，出 ${count} 道练习题，用来检验读者是否真的理解。

出题要求：
1. 题型只用 single（单选）、multi（多选）、judge（判断）
2. 每题 3 到 4 个选项，干扰项必须合理，不能一眼排除
3. 判断题的选项固定为「正确」「错误」
4. answer 用选项字母表示，多选写多个字母，如 ["A","C"]
5. explain 讲清为什么，不超过 80 字
6. 不要出纯记忆题，要考理解和边界情况

${OUTPUT_RULE}

JSON 结构：
{"quiz":[{"type":"single","stem":"题干","options":[{"key":"A","text":"选项"}],"answer":["A"],"explain":"解析","cite":{"doc":"资料名","snippet":"原文片段"}}]}`;
}

/** 资料很短时一次生成整包，省两轮往返 */
export function oneShotPrompt({ title }) {
  return `你是课享的学习设计助手。请依据课程资料，为「${title}」生成一份完整学习页数据。

${OUTPUT_RULE}

JSON 结构：
{"meta":{"title":"${title}","subject":"学科名","source":"资料名"},
 "outline":[{"id":"s1","title":"小节标题","goal":"学习目标"}],
 "sections":[{"id":"s1","title":"小节标题","goal":"学习目标","blocks":[{"type":"definition","title":"","text":"","cite":{"doc":"","snippet":""}}]}],
 "quiz":[{"type":"single","sectionId":"s1","stem":"","options":[{"key":"A","text":""}],"answer":["A"],"explain":""}],
 "glossary":[{"term":"术语","def":"解释"}]}

要求：3 到 4 个小节，每节 3 到 4 张卡片，共 4 到 6 道题，术语表 4 到 6 条。`;
}
