import { accountApi } from './account';
import { adminApi } from './admin';
import { memberApi } from './member';

export { ApiError } from './client';

export const api = { ...accountApi, ...memberApi, ...adminApi };
