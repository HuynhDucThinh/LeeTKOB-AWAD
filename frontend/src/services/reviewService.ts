import { API_ENDPOINTS } from '@/config/constants'
import type { ReviewItem, ReviewQueuePageResponse, SubmitTaDecisionPayload } from '@/types/review'
import { apiClient } from './api'

export const reviewService = {
  async getQueue(labId: number): Promise<ReviewItem[]> {
    const response = await apiClient.get<ReviewQueuePageResponse>(
      API_ENDPOINTS.labs.reviewQueue(labId),
    )
    return response.data.items
  },

  async decide(
    labId: number,
    submissionId: number,
    constraintId: string,
    payload: SubmitTaDecisionPayload,
  ): Promise<ReviewItem> {
    const response = await apiClient.put<ReviewItem>(
      API_ENDPOINTS.labs.reviewDecision(labId, submissionId, constraintId),
      payload,
    )
    return response.data
  },
}
