# 观众端 H5
# 构建：docker build -t yichen-drama-h5:local .

FROM node:22-alpine AS build
WORKDIR /src

# 先装依赖，层可缓存；有 lock 时必须用 ci，保证与本地一致
COPY package.json package-lock.json ./
RUN npm ci

COPY . .
RUN npm run build

FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /src/dist /usr/share/nginx/html
EXPOSE 80
HEALTHCHECK --interval=30s --timeout=3s --retries=3 \
    CMD wget -qO- http://127.0.0.1/ >/dev/null || exit 1