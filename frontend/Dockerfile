FROM node:22-alpine AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
ARG VITE_API_BASE_URL=/api/v1
ARG VITE_ENABLE_API_MOCKS=false
ARG VITE_ENABLE_MOCK_AUTH=false
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL \
    VITE_ENABLE_API_MOCKS=$VITE_ENABLE_API_MOCKS \
    VITE_ENABLE_MOCK_AUTH=$VITE_ENABLE_MOCK_AUTH
RUN npm run build

FROM nginx:1.27-alpine
COPY frontend/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
