# ---- Build -------------------------------------------------------------------
FROM node:20-alpine AS build
WORKDIR /app
COPY package.json yarn.lock ./
RUN yarn install --frozen-lockfile --non-interactive
COPY . .
ARG VITE_CURRENCY=USD
ENV VITE_CURRENCY=${VITE_CURRENCY}
RUN yarn build

# ---- Serve (unprivileged nginx, listens on 8080) ------------------------------
FROM nginxinc/nginx-unprivileged:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
