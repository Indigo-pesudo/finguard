import '@testing-library/jest-dom/vitest'
import { cleanup, configure } from '@testing-library/react'
import { afterEach } from 'vitest'

// Only failing tests wait this long. The default of one second is too short for a busy computer.
configure({ asyncUtilTimeout: 5000 })
afterEach(cleanup)
