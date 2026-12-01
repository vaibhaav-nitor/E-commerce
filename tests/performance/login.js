// The gateway limits credential endpoints. Raise GATEWAY_LOGIN_RATE and GATEWAY_LOGIN_BURST (see
// the "Load tests" section of README.md) when you want to load test authentication itself.
import { login, options as buildOptions, pause, registerUser } from './lib/common.js';

export const options = buildOptions(1500);

export function setup() {
  return registerUser('k6-login');
}

export default function (user) {
  login(user.email, user.password);
  pause();
}
