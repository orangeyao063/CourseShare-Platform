# 关系查询、索引与事务｜演示讲义

> 课享演示资料 · 数据库系统原理 · 原创教学示例

## 核心概念

关系查询用表连接表达记录之间的关联。复合索引按定义顺序组织键，(student_id, course_id) 适合按学生查选课及按学生加课程查记录。事务把多个操作纳入一个提交单元，失败后可回滚；约束负责阻止不合法状态。

## 例子

设 enrollment(student_id, course_id) 为选课表，course(id, title) 为课程表。查询某学生课程时按 course.id=enrollment.course_id 连接。给 enrollment 建联合唯一键可以阻止重复选同一门课。限额扣减用 UPDATE course SET seats=seats-1 WHERE id=? AND seats>0，受影响行数为 1 后再写选课记录，两步放入同一事务。

## 读后自测

两位同学同时抢最后一个名额，为什么不宜先读 seats 再决定写入？
