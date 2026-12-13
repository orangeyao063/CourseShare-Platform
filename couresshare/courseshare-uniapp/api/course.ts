import request from './request'

// 课程相关接口（对应后端 CourseController）
export function listCourses(page = 0, size = 20): Promise<unknown> {
  return request({ url: `/courses?page=${page}&size=${size}` })
}

export function getCourse(id: string): Promise<unknown> {
  return request({ url: `/courses/${id}` })
}

export function createCourse(course: Record<string, unknown>): Promise<unknown> {
  return request({ url: '/courses', method: 'POST', data: course })
}

export function listMaterials(courseId: string): Promise<unknown> {
  return request({ url: `/materials?courseId=${courseId}` })
}
