import React, {useState} from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import {ACCESS_REVIEW_ROLE_QUERY} from '../../../graphql/accessReviewQueries';
import ReviewResult from './ReviewResult';
import {useReviewView} from './useReviewView';
import {entryColumns, fileNamePart, formatRole} from './formats';
import styles from './AccessReview.module.scss';

const ROLE_ID = 'content-reports-access-review-role';

const RoleView = ({executeQuery, roles}) => {
    const {t} = useTranslation('contentReportReact');
    // On the server, the first role stands for the full administrators. A site can have no role
    const [role, setRole] = useState(roles[0]);
    const view = useReviewView({executeQuery, query: ACCESS_REVIEW_ROLE_QUERY, fileName: `role-${fileNamePart(role)}`, filters: role ? {role} : null});

    if (!role) {
        return <p className={styles.info}>{t('accessReview.role.none')}</p>;
    }

    return (
        <>
            <div className={styles.field}>
                <label htmlFor={ROLE_ID}>{t('accessReview.columns.role')}</label>
                <select id={ROLE_ID} className={styles.input} value={role} onChange={event => setRole(event.target.value)}>
                    {roles.map(name => <option key={name} value={name}>{formatRole(name, t)}</option>)}
                </select>
            </div>
            <ReviewResult
                view={view}
                caption={t('accessReview.role.caption', {role: formatRole(role, t)})}
                emptyText={t('accessReview.role.empty')}
                columns={[
                    {key: 'path', label: t('accessReview.columns.holder'), render: row => row.path || row.principal},
                    {key: 'kind', label: t('accessReview.columns.kind'), render: row => t(`accessReview.kinds.${row.kind}`)},
                    ...entryColumns(t)
                ]}
            />
        </>
    );
};

RoleView.propTypes = {
    executeQuery: PropTypes.func.isRequired,
    roles: PropTypes.arrayOf(PropTypes.string).isRequired
};

export default RoleView;
