import type { RouteObject } from 'react-router'
import { HomePage } from '@/app/HomePage'
import { Layout } from '@/app/Layout'
import { NotFoundPage } from '@/app/NotFoundPage'

export const routes: RouteObject[] = [
  {
    path: '/',
    Component: Layout,
    children: [
      { index: true, Component: HomePage },
      { path: '*', Component: NotFoundPage },
    ],
  },
]
