import { afterEach, describe, expect, it } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import BidCanceledNotice from './BidCanceledNotice';

afterEach(cleanup);

describe('BidCanceledNotice', () => {
  it('취소된 공고에는 안내를 보여준다', () => {
    render(<BidCanceledNotice status="CANCELED" />);
    expect(screen.getByRole('alert').textContent).toContain('취소된 공고입니다');
  });

  it('진행 중인 공고에는 안내를 보여주지 않는다', () => {
    render(<BidCanceledNotice status="OPEN" />);
    expect(screen.queryByRole('alert')).toBeNull();
  });
});

