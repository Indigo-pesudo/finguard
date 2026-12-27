import type { RouteObject } from 'react-router'
import { HomePage } from '@/app/HomePage'
import { Layout } from '@/app/Layout'
import { NotFoundPage } from '@/app/NotFoundPage'
import { GuestsOnly, RequireLogin } from '@/features/auth/guards'
import { LoginPage } from '@/features/auth/LoginPage'
import { RegisterPage } from '@/features/auth/RegisterPage'

export const routes: RouteObject[] = [
  {
    path: '/',
    Component: Layout,
    children: [
      { Component: RequireLogin, children: [{ index: true, Component: HomePage }] },
      {
        Component: GuestsOnly,
        children: [
          { path: 'login', Component: LoginPage },
          { path: 'register', Component: RegisterPage },
        ],
      },
      { path: '*', Component: NotFoundPage },
    ],
  },
]
