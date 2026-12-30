import { QueryState } from '@/components/common/QueryState';
import { CodeBlock } from '@/components/ui/CodeBlock';
import { Card } from '@/components/ui/Card';
import { useJobExecutions } from '@/hooks/useJobs';
import type { Job, JobExecution } from '@/types/job';
import { formatDateTime, formatDuration } from '@/utils/format';
import { isJobActive } from '@/utils/jobActions';

import { JobStatusBadge } from './JobStatusBadge';

function parseJsonBody(value: unknown): unknown {
  if (typeof value !== 'string') return value;
  try {
    const parsed: unknown = JSON.parse(value);
    return parsed !== null && typeof parsed === 'object' ? parsed : value;
  } catch {
    return value;
  }
}

function ExecutionResultView({ result }: { result: NonNullable<JobExecution['result']> }) {
  const statusCode = result.statusCode;
  const mode = result.mode;
  const accepted = result.accepted;
  const taskType = result.taskType;
  const message = result.message;
  const responseBody = result.responseBody;
  const payload = result.payload;
  const responseTruncated = result.responseTruncated === true;
  const knownKeys = new Set([
    'statusCode', 'mode', 'accepted', 'taskType', 'message', 'responseBody',
    'payload', 'responseTruncated',
  ]);
  const extraEntries = Object.entries(result).filter(([key]) => !knownKeys.has(key));

  return (
    <div className="min-w-64 space-y-2 rounded-md border border-slate-200 bg-white p-3">
      <div className="flex flex-wrap items-center gap-1.5">
        {typeof statusCode === 'number' && (
          <span className="rounded-full bg-emerald-50 px-2 py-0.5 font-medium text-emerald-700">
            HTTP {statusCode}
          </span>
        )}
        {typeof mode === 'string' && (
          <span className="rounded-full bg-indigo-50 px-2 py-0.5 font-medium text-indigo-700">
            {mode.replaceAll('_', ' ')}
          </span>
        )}
        {typeof accepted === 'boolean' && (
          <span className="rounded-full bg-slate-100 px-2 py-0.5 text-slate-700">
            {accepted ? 'Accepted' : 'Not accepted'}
          </span>
        )}
      </div>

      {typeof taskType === 'string' && (
        <p className="font-mono text-xs text-slate-600">{taskType}</p>
      )}
      {typeof message === 'string' && <p className="text-slate-700">{message}</p>}
      {responseTruncated && (
        <p className="text-amber-700">Response body was truncated to the configured size limit.</p>
      )}

      {responseBody != null && (
        <details>
          <summary className="cursor-pointer font-medium text-indigo-700 hover:underline">
            Response body
          </summary>
          <CodeBlock value={parseJsonBody(responseBody)} className="mt-2 max-w-xl" />
        </details>
      )}
      {payload != null && (
        <details>
          <summary className="cursor-pointer font-medium text-indigo-700 hover:underline">
            Payload
          </summary>
          <CodeBlock value={payload} className="mt-2 max-w-xl" />
        </details>
      )}
      {extraEntries.map(([key, value]) => (
        <details key={key}>
          <summary className="cursor-pointer font-medium text-indigo-700 hover:underline">
            {key}
          </summary>
          <CodeBlock value={value} className="mt-2 max-w-xl" />
        </details>
      ))}
    </div>
  );
}

/** Every execution attempt, newest first, from `GET /jobs/:id/executions`. */
export function ExecutionHistory({ job }: { job: Job }) {
  const {
    data: executions = [],
    isPending,
    error,
    refetch,
  } = useJobExecutions(job.id, {
    live: isJobActive(job.status),
  });

  return (
    <Card
      title="Execution history"
      description={`${job.attempts} ${job.attempts === 1 ? 'attempt' : 'attempts'}`}
    >
      <QueryState
        isPending={isPending}
        error={error}
        isEmpty={executions.length === 0}
        emptyMessage="This job hasn't run yet."
        onRetry={() => void refetch()}
      >
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-slate-200 text-sm">
            <caption className="sr-only">Execution attempts, newest first</caption>
            <thead>
              <tr className="text-left text-xs font-semibold tracking-wide text-slate-500 uppercase">
                <th scope="col" className="py-2 pr-4">
                  Attempt
                </th>
                <th scope="col" className="py-2 pr-4">
                  Status
                </th>
                <th scope="col" className="py-2 pr-4">
                  Started
                </th>
                <th scope="col" className="py-2 pr-4">
                  Finished
                </th>
                <th scope="col" className="py-2 pr-4 text-right">
                  Duration
                </th>
                <th scope="col" className="py-2 pr-4">
                  Worker
                </th>
                <th scope="col" className="py-2 pr-4">
                  Result
                </th>
                <th scope="col" className="py-2">
                  Error
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 align-top">
              {executions.map((execution) => (
                <tr key={execution.id}>
                  <td className="py-2.5 pr-4 font-medium text-slate-900 tabular-nums">
                    #{execution.attempt}
                  </td>
                  <td className="py-2.5 pr-4">
                    <JobStatusBadge status={execution.status} />
                  </td>
                  <td className="py-2.5 pr-4 whitespace-nowrap text-slate-600">
                    {formatDateTime(execution.startedAt)}
                  </td>
                  <td className="py-2.5 pr-4 whitespace-nowrap text-slate-600">
                    {formatDateTime(execution.finishedAt)}
                  </td>
                  <td className="py-2.5 pr-4 text-right text-slate-600 tabular-nums">
                    {execution.durationMs != null ? formatDuration(execution.durationMs) : '—'}
                  </td>
                  <td className="py-2.5 pr-4 font-mono text-xs text-slate-600">
                    {execution.workerId ?? '—'}
                  </td>
                  <td className="min-w-48 py-2.5 pr-4 text-xs text-slate-700">
                    {execution.result ? (
                      <details>
                        <summary className="cursor-pointer text-indigo-700 hover:underline">
                          View result
                        </summary>
                        <div className="mt-2">
                          <ExecutionResultView result={execution.result} />
                        </div>
                      </details>
                    ) : (
                      <span className="text-slate-400">—</span>
                    )}
                  </td>
                  <td className="min-w-48 py-2.5 text-xs text-red-700">
                    {execution.error ? (
                      <>
                        {execution.error.message}
                        {execution.error.code && (
                          <code className="ml-1 font-mono text-red-500">
                            ({execution.error.code})
                          </code>
                        )}
                      </>
                    ) : (
                      <span className="text-slate-400">—</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </QueryState>
    </Card>
  );
}
