FROM python:3.11-slim
WORKDIR /app/buyer-agent-python
ENV PYTHONUNBUFFERED=1

COPY buyer-agent-python/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY buyer-agent-python/*.py ./
COPY frontend/ /app/frontend/

EXPOSE 3000
CMD ["python", "api_server.py"]
